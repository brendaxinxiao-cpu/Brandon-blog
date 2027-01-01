"""Create an RSA signing JWK outside the checkout. Requires cryptography."""
import base64
import json
import os
import sys
import uuid
from cryptography.hazmat.primitives.asymmetric import rsa


def encode(n):
    data = n.to_bytes((n.bit_length() + 7) // 8, 'big')
    return base64.urlsafe_b64encode(data).rstrip(b'=').decode('ascii')


key = rsa.generate_private_key(public_exponent=65537, key_size=3072).private_numbers()
public = key.public_numbers
values = dict(n=public.n, e=public.e, d=key.d, p=key.p, q=key.q,
              dp=key.dmp1, dq=key.dmq1, qi=key.iqmp)
jwk = {name: encode(value) for name, value in values.items()}
jwk.update(kty='RSA', kid=str(uuid.uuid4()), use='sig', alg='RS256')
os.umask(0o077)
with open(sys.argv[1], 'x', encoding='ascii') as output:
    json.dump(jwk, output)
