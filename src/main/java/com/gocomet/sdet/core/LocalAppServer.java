package com.gocomet.sdet.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;

/**
 * A ~60-line static file server built on the JDK's own {@code com.sun.net.httpserver}.
 *
 * <p>Why not just point Selenium at a {@code file://} URL? Because the Dockerised Grid
 * runs the browser inside a container, which has no view of the host filesystem. Serving
 * over HTTP on {@code 0.0.0.0} means the exact same test code works against a local
 * driver and against a Grid node, with only the hostname differing.
 *
 * <p>No extra dependency, no npm, nothing to install.
 */
public final class LocalAppServer implements AutoCloseable {

    private final HttpServer server;
    private final Path root;

    public LocalAppServer(Path root) throws IOException {
        this.root = root.toAbsolutePath().normalize();
        if (!Files.isDirectory(this.root)) {
            throw new IOException("App root does not exist: " + this.root);
        }
        // Port 0 = let the OS pick a free one, so parallel suites never collide.
        this.server = HttpServer.create(new InetSocketAddress("0.0.0.0", 0), 0);
        this.server.createContext("/", this::handle);
        this.server.setExecutor(Executors.newFixedThreadPool(4));
        this.server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public String baseUrl(String host) {
        return "http://" + host + ":" + port() + "/";
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String rawPath = exchange.getRequestURI().getPath();
            if (rawPath == null || rawPath.equals("/")) {
                rawPath = "/index.html";
            }

            Path target = root.resolve(rawPath.substring(1)).normalize();
            // Path traversal guard: a resolved path must stay inside the served root.
            if (!target.startsWith(root) || !Files.isRegularFile(target)) {
                byte[] body = "404 Not Found".getBytes();
                exchange.sendResponseHeaders(404, body.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }
                return;
            }

            byte[] body = Files.readAllBytes(target);
            exchange.getResponseHeaders().add("Content-Type", contentType(target));
            exchange.getResponseHeaders().add("Cache-Control", "no-store");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        }
    }

    private static String contentType(Path p) {
        String n = p.getFileName().toString().toLowerCase();
        if (n.endsWith(".html")) return "text/html; charset=utf-8";
        if (n.endsWith(".css")) return "text/css; charset=utf-8";
        if (n.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (n.endsWith(".json")) return "application/json; charset=utf-8";
        if (n.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
