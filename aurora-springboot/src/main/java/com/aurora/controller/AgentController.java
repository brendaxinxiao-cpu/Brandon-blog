package com.aurora.controller;

import com.aurora.model.dto.UserDetailsDTO;
import com.aurora.rag.ArticleIndex;
import com.aurora.util.UserUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@RestController
public class AgentController {
    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS).readTimeout(65, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS).followRedirects(false)
            .retryOnConnectionFailure(false).build();
    private final Semaphore slots = new Semaphore(8);
    private final ObjectMapper mapper;
    private final ArticleIndex index;
    private final String url;
    private final String token;

    public AgentController(ObjectMapper mapper, ArticleIndex index,
                           @Value("${aurora.agent.url:http://127.0.0.1:8010}") String url,
                           @Value("${aurora.agent.token:}") String token) {
        this.mapper = mapper;
        this.index = index;
        this.url = url;
        this.token = token;
    }

    public static class Chat {
        public String session_id;
        public String message;
    }

    @PostMapping(value = "/ai/chat", consumes = "application/json", produces = "text/event-stream")
    public void chat(@org.springframework.web.bind.annotation.RequestBody Chat chat,
                     HttpServletResponse response) throws IOException {
        Authentication auth = UserUtil.getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof UserDetailsDTO)) {
            response.setStatus(401);
            return;
        }
        if (chat.session_id == null || !chat.session_id.matches("[a-zA-Z0-9_-]{1,64}")
                || chat.message == null || chat.message.trim().isEmpty() || chat.message.length() > 2000) {
            response.setStatus(400);
            return;
        }
        if (token.trim().isEmpty()) {
            response.setStatus(503);
            return;
        }
        Integer userId = ((UserDetailsDTO) auth.getPrincipal()).getId();
        // Bound the number of servlet threads occupied by live streams.
        if (!slots.tryAcquire()) {
            response.setStatus(429);
            return;
        }
        try {
            ObjectNode payload = mapper.createObjectNode().put("user_id", userId)
                    .put("session_id", chat.session_id).put("message", chat.message);
            payload.set("passages", mapper.valueToTree(index.search(chat.message)));
            Request request = new Request.Builder().url(url + "/api/v1/agent/chat")
                    .header("Authorization", "Bearer " + token)
                    .post(RequestBody.create(payload.toString(), MediaType.get("application/json"))).build();
            forward(request, response);
        } finally {
            slots.release();
        }
    }

    private void forward(Request request, HttpServletResponse response) throws IOException {
        try (Response upstream = client.newCall(request).execute()) {
            if (!upstream.isSuccessful() || upstream.body() == null ||
                    !upstream.header("Content-Type", "").startsWith("text/event-stream")) {
                response.setStatus(upstream.code() == 409 ? 409 : 502);
                return;
            }
            response.setContentType("text/event-stream;charset=UTF-8");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Accel-Buffering", "no");
            InputStream input = upstream.body().byteStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                response.getOutputStream().write(buffer, 0, count);
                response.flushBuffer();
            }
        } catch (IOException ex) {
            if (!response.isCommitted()) {
                response.setStatus(502);
            } else {
                response.getOutputStream().write(("\n\nevent: error\ndata: {\"code\":\"upstream_error\"}\n\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
        }
    }
}
