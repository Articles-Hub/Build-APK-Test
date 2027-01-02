package com.example.textedit;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * HTTP thật cho con bot (HttpURLConnection, không thư viện ngoài). Chỉ HTTPS; chuyển hướng chỉ được theo trong cùng
 * máy chủ (token không bao giờ bị gửi sang nơi khác). {@link #abort()} có tác dụng vĩnh viễn: ngắt các yêu cầu đang
 * chạy và từ chối yêu cầu mới.
 */
final class GitHttpImpl implements GitHttp {
    private static final int MAX_BODY = 64 * 1024 * 1024;
    private static final int MAX_HOPS = 4;

    private volatile boolean aborted;
    private final Set<HttpURLConnection> live = Collections.synchronizedSet(new HashSet<HttpURLConnection>());

    @Override
    public Resp request(String method, String url, Map<String, String> headers, byte[] body) throws IOException {
        URL first = new URL(url);
        String cur = url;
        String m = method;
        byte[] b = body;
        for (int hop = 0; hop <= MAX_HOPS; hop++) {
            if (aborted) throw new IOException("aborted");
            URL u = new URL(cur);
            if (!"https".equals(u.getProtocol()) || !u.getHost().equalsIgnoreCase(first.getHost())) {
                throw new IOException("blocked redirect");
            }
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            live.add(c);
            try {
                if (aborted) throw new IOException("aborted");
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(60000);
                c.setRequestMethod(m);
                c.setRequestProperty("User-Agent", "TextEdit-Android");
                if (headers != null) {
                    for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
                }
                if (b != null) {
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(b.length);
                    OutputStream os = c.getOutputStream();
                    try {
                        os.write(b);
                    } finally {
                        os.close();
                    }
                }
                int code = c.getResponseCode();
                Map<String, String> hs = new HashMap<>();
                for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
                    if (e.getKey() == null || e.getValue() == null || e.getValue().isEmpty()) continue;
                    hs.put(e.getKey().toLowerCase(Locale.US), e.getValue().get(0));
                }
                String loc = hs.get("location");
                if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && loc != null) {
                    cur = new URL(u, loc).toString();
                    if (code == 303) {
                        m = "GET";
                        b = null;
                    }
                    continue;
                }
                InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                byte[] data = new byte[0];
                if (in != null) {
                    ByteArrayOutputStream buf = new ByteArrayOutputStream();
                    try {
                        byte[] chunk = new byte[16384];
                        int n;
                        while ((n = in.read(chunk)) > 0) {
                            if (buf.size() + n > MAX_BODY) throw new IOException("response too large");
                            buf.write(chunk, 0, n);
                        }
                    } finally {
                        in.close();
                    }
                    data = buf.toByteArray();
                }
                return new Resp(code, data, hs);
            } catch (IOException e) {
                if (aborted) throw new IOException("aborted");
                throw e;
            } finally {
                live.remove(c);
                c.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }

    @Override
    public void abort() {
        aborted = true;
        HttpURLConnection[] all;
        synchronized (live) {
            all = live.toArray(new HttpURLConnection[0]);
        }
        for (HttpURLConnection c : all) {
            try {
                c.disconnect();
            } catch (Exception ignored) {
                // đang ngắt dở: bỏ qua
            }
        }
    }
}
