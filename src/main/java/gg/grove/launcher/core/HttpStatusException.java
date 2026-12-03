package gg.grove.launcher.core;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpHeaders;

/**
 * HTTP failures carry the response body and headers because Microsoft and
 * Ely.by put the useful part of an error there, not in the status line.
 */
public final class HttpStatusException extends IOException {

    private final int status;
    private final String body;
    private final HttpHeaders headers;

    public HttpStatusException(String method, URI uri, int status, String body, HttpHeaders headers) {
        super(method + " " + uri + " returned " + status);
        this.status = status;
        this.body = body == null ? "" : body;
        this.headers = headers;
    }

    public int status() {
        return status;
    }

    public String body() {
        return body;
    }

    public HttpHeaders headers() {
        return headers;
    }

    public String header(String name) {
        return headers.firstValue(name).orElse(null);
    }
}
