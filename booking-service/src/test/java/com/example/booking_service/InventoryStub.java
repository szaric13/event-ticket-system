package com.example.booking_service;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Plays Inventory over real HTTP, so timeouts and error bodies behave as they do in production. */
class InventoryStub {

    record Reply(int status, String code, Duration delay) {
    }

    static final Reply HELD = new Reply(204, null, Duration.ZERO);
    static final Reply SOLD_OUT = new Reply(409, "SOLD_OUT", Duration.ZERO);
    static final Reply NO_SUCH_EVENT = new Reply(404, "EVENT_NOT_FOUND", Duration.ZERO);
    static final Reply PROXY_404 = new Reply(404, null, Duration.ZERO);
    static final Reply ERROR = new Reply(500, null, Duration.ZERO);
    static final Reply HANGS = new Reply(204, null, Duration.ofSeconds(2));

    private final HttpServer server;
    private final ConcurrentLinkedQueue<Reply> scripted = new ConcurrentLinkedQueue<>();
    private final List<String> reservationIds = new CopyOnWriteArrayList<>();

    InventoryStub() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/internal/reservations/", this::handle);
        server.setExecutor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
        server.start();
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** Replies in this order, then HELD. */
    void willReply(Reply... replies) {
        scripted.clear();
        reservationIds.clear();
        scripted.addAll(List.of(replies));
    }

    List<String> receivedReservationIds() {
        return reservationIds;
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        reservationIds.add(path.substring(path.lastIndexOf('/') + 1));
        Reply reply = scripted.isEmpty() ? HELD : scripted.poll();
        try {
            Thread.sleep(reply.delay());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        byte[] body = reply.code() == null ? new byte[0]
                : "{\"status\":%d,\"code\":\"%s\"}".formatted(reply.status(), reply.code()).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/problem+json");
        exchange.sendResponseHeaders(reply.status(), body.length == 0 ? -1 : body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
