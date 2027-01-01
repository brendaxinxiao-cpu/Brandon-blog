"""Run against isolated local services and a dedicated email account."""
import base64
import hashlib
import os
import re
import secrets
from urllib.parse import urlencode, urlsplit, parse_qs
from playwright.sync_api import sync_playwright

issuer = os.environ['AUTH_ISSUER']
api = os.environ['TEST_API']
assert urlsplit(issuer).hostname in ('localhost', '127.0.0.1')
assert urlsplit(api).hostname in ('localhost', '127.0.0.1')


def authorize(session, client, login=False):
    callback = os.environ[client.upper() + '_REDIRECT_URI']
    state = secrets.token_urlsafe(24)
    verifier = secrets.token_urlsafe(32)
    digest = hashlib.sha256(verifier.encode()).digest()
    params = dict(client_id=client, response_type='code', scope='openid',
                  redirect_uri=callback, state=state, code_challenge_method='S256',
                  code_challenge=base64.urlsafe_b64encode(digest).decode().rstrip('='))
    response = session.get(issuer + '/oauth2/authorize?' + urlencode(params),
                           headers={'Accept': 'text/html'}, max_redirects=0)
    if login:
        assert response.headers['location'].endswith('/login')
        page = session.get(issuer + '/login').text()
        csrf = re.search('name="_csrf" value="([^"]+)"', page)[1]
        redirect = session.post(issuer + '/login', form=dict(
            username=os.environ['TEST_USER'], password=os.environ['TEST_PASSWORD'],
            _csrf=csrf), max_redirects=0).headers['location']
        assert redirect.startswith(issuer + '/oauth2/authorize?')
        response = session.get(redirect, max_redirects=0)
    location = response.headers['location']
    assert location.startswith(callback + '?')
    result = parse_qs(urlsplit(location).query)
    assert result['state'] == [state]
    return dict(client=client, code=result['code'][0], verifier=verifier)


def exchange(session, payload):
    response = session.post(api + '/users/sso', data=payload)
    result = response.json()
    if result.get('flag'):
        assert result['data']['token']
        return result['data']['token']
    assert result.get('message') in ('统一登录授权失败，请重新登录', '账号已禁用或没有访问权限'), result.get('message')
    return False


def menu_access(session, token):
    response = session.get(api + '/admin/user/menus', headers={'Authorization': 'Bearer ' + token})
    return response.status == 200 and response.json().get('flag') is True


def logout(session):
    account = session.get(issuer + '/signout').text()
    csrf = re.search('name="_csrf" value="([^"]+)"', account)[1]
    assert session.post(issuer + '/logout', form={'_csrf': csrf}, max_redirects=0).status == 302
    assert session.get(issuer + '/', max_redirects=0).status == 302


with sync_playwright() as pw:
    session = pw.request.new_context()
    assert session.get(issuer + '/.well-known/openid-configuration').json()['issuer'] == issuer
    blog = authorize(session, 'blog', login=True)
    assert exchange(session, blog)
    assert not exchange(session, blog), 'replay accepted'
    invalid = authorize(session, 'blog')
    invalid['verifier'] = secrets.token_urlsafe(32)
    assert not exchange(session, invalid), 'wrong verifier accepted'
    wrong_client = authorize(session, 'blog')
    wrong_client['client'] = 'admin'
    assert not exchange(session, wrong_client), 'code accepted by different client'
    admin = authorize(session, 'admin')
    token = exchange(session, admin)
    assert bool(token) == (os.getenv('TEST_ADMIN') == '1')
    if token:
        assert menu_access(session, token)
    logout(session)
    if token:
        assert not menu_access(session, token)
        fresh = exchange(session, authorize(session, 'admin', login=True))
        assert menu_access(session, fresh)
        assert not menu_access(session, token), 'old token revived after re-login'
        logout(session)
    print('PASS discovery, login, PKCE, replay, client isolation, SSO, admin role, logout')
