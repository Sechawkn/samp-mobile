package com.sampmobile.launcher.gamedata;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;

public final class OkHttpTransport implements Transport {
    private static final Pattern CONTENT_RANGE = Pattern.compile("bytes (\\d+)-");

    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            // never follow a redirect from https down to http
            .followSslRedirects(false)
            .build();
    private volatile Call current;

    @Override
    public Response get(String url, long offset) throws IOException {
        Request.Builder request = new Request.Builder().url(url)
                // byte offsets must match the file on the server
                .header("Accept-Encoding", "identity");
        if (offset > 0) request.header("Range", "bytes=" + offset + "-");
        Call call = client.newCall(request.build());
        current = call;
        okhttp3.Response response = call.execute();

        long start = -1;
        String range = response.header("Content-Range");
        if (range != null) {
            Matcher matcher = CONTENT_RANGE.matcher(range);
            if (matcher.find()) start = Long.parseLong(matcher.group(1));
        }
        final long rangeStart = start;
        return new Response() {
            @Override
            public int status() {
                return response.code();
            }

            @Override
            public long rangeStart() {
                return rangeStart;
            }

            @Override
            public InputStream body() throws IOException {
                if (response.body() == null) throw new IOException("empty response");
                return response.body().byteStream();
            }

            @Override
            public void close() {
                response.close();
            }
        };
    }

    @Override
    public void abort() {
        Call call = current;
        if (call != null) call.cancel();
    }
}
