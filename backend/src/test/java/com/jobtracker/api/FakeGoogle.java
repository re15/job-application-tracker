package com.jobtracker.api;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** A tiny stand-in for Google's token, userinfo and Calendar endpoints, recording what it receives. */
final class FakeGoogle {

    record Call(String method, String path, String body) {
    }

    static final FakeGoogle INSTANCE = new FakeGoogle();

    final List<Call> calls = new CopyOnWriteArrayList<>();
    private final AtomicInteger eventIds = new AtomicInteger();
    private final HttpServer server;

    private FakeGoogle() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String path = exchange.getRequestURI().getPath();
            calls.add(new Call(exchange.getRequestMethod(), path, body));
            String response;
            int status = 200;
            if (path.equals("/token")) {
                response = body.contains("code=bad-code") ? null
                        : "{\"access_token\":\"access-123\",\"refresh_token\":\"refresh-456\",\"expires_in\":3600}";
                if (response == null) {
                    status = 400;
                    response = "{\"error\":\"invalid_grant\"}";
                }
            } else if (path.equals("/userinfo")) {
                response = "{\"email\":\"someone@gmail.example\"}";
            } else if (path.endsWith("/events") && exchange.getRequestMethod().equals("POST")) {
                response = "{\"id\":\"evt" + eventIds.incrementAndGet() + "\"}";
            } else if (exchange.getRequestMethod().equals("DELETE")) {
                status = 204;
                response = null;
            } else {
                response = "{}";
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (response == null) {
                exchange.sendResponseHeaders(status, -1);
            } else {
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    List<Call> callsTo(String method, String pathPart) {
        return calls.stream().filter(c -> c.method().equals(method) && c.path().contains(pathPart)).toList();
    }
}
