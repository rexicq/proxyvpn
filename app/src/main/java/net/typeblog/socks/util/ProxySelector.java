package net.typeblog.socks.util;

import android.os.AsyncTask;
import android.util.Log;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.Buffer;
import okio.BufferedSource;

public class ProxySelector {

    public interface LatencyCallback {
        void onLatencyMeasured(String proxyStr, long latency);
    }

    public interface SpeedTestCallback {
        void onSpeedResult(String proxyStr, float speedMbps);
    }

    public interface BestProxyCallback {
        void onBestProxyFound(String bestProxy);
    }

    public interface ProxyTestCallback {
        void onProxyTestResult(String proxyStr, boolean success, String errorMessage);
    }

    public static class ProxyAuth {
        String host;
        int port;
        String username;
        String password;

        ProxyAuth(String host, int port, String username, String password) {
            this.host = host;
            this.port = port;
            this.username = username;
            this.password = password;
        }
    }

    public static void pickFastestProxy(List<String> proxies, BestProxyCallback callback, ProxyTestCallback testCallback) {
        if (proxies == null || proxies.isEmpty()) {
            if (callback != null) callback.onBestProxyFound(null);
            return;
        }

        new AsyncTask<Void, Void, String>() {
            @Override
            protected String doInBackground(Void... voids) {
                for (String proxy : proxies) {
                    ProxyAuth proxyAuth = parseProxy(proxy);
                    if (proxyAuth == null) continue;

                    if (!testProxySupportsHttps(proxyAuth)) {
                        if (testCallback != null)
                            testCallback.onProxyTestResult(proxy, false, "Не поддерживает HTTPS или авторизация не удалась");
                        continue;
                    }

                    long latency = testSyncLatency(proxyAuth);
                    if (latency == -1 || latency > 1000) {
                        if (testCallback != null)
                            testCallback.onProxyTestResult(proxy, false, "Прокси медленный или не отвечает");
                        continue;
                    }

                    if (testCallback != null)
                        testCallback.onProxyTestResult(proxy, true, "Прокси прошёл все проверки");

                    return proxy;
                }
                return null;
            }

            @Override
            protected void onPostExecute(String result) {
                if (callback != null) {
                    callback.onBestProxyFound(result);
                }
            }
        }.execute();
    }
    public interface AwsProxyCallback {
        void onResult(boolean isAvailable, ProxyAuth auth, String errorMessage);
    }
    public static void testAndConnectAwsProxy(String host, int port, String username, String password, AwsProxyCallback callback) {
        new Thread(() -> {
            Socket socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(host, port), 5000);

                ProxyAuth auth = null;
                if (username != null && password != null && !username.isEmpty()) {

                    if (username != null && password != null && !username.isEmpty()) {
                        auth = new ProxyAuth(host, port, username, password);
                    }
                }

                boolean isAvailable = initiateSocks5HttpsTunnel(socket, auth);
                socket.close();

                callback.onResult(isAvailable, auth, null);

            } catch (Exception e) {
                callback.onResult(false, null, e.getMessage());
            }
        }).start();
    }
    private static ProxyAuth parseProxy(String proxyStr) {
        String[] parts = proxyStr.split(":");
        if (parts.length < 2) return null;

        String host = parts[0];
        int port;
        try {
            port = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return null;
        }

        String username = null;
        String password = null;
        if (parts.length >= 4) {
            username = parts[2];
            password = parts[3];
        }

        return new ProxyAuth(host, port, username, password);
    }

    private static long testSyncLatency(ProxyAuth proxyAuth) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(proxyAuth.host, proxyAuth.port), 3000);

            long start = System.nanoTime();

            // Простая TLS-сессия через SOCKS5 чтобы измерить задержку
            if (!initiateSocks5HttpsTunnel(socket, proxyAuth)) return -1L;

            long end = System.nanoTime();
            return (end - start) / 1_000_000; // миллисекунды
        } catch (IOException e) {
            Log.e("ProxySelector", "Latency test failed", e);
            return -1L;
        }
    }

    public static boolean testProxySupportsHttps(ProxyAuth proxyAuth) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(proxyAuth.host, proxyAuth.port), 5000);
            return initiateSocks5HttpsTunnel(socket, proxyAuth);
        } catch (IOException e) {
            Log.e("ProxySelector", "Ошибка при проверке соединения", e);
            return false;
        }
    }

     public static boolean initiateSocks5HttpsTunnel(Socket socket, ProxyAuth proxyAuth) throws IOException {
        OutputStream out = socket.getOutputStream();
        InputStream in = socket.getInputStream();

        // handshake auth methods
        if (proxyAuth.username != null && proxyAuth.password != null) {
            out.write(new byte[]{0x05, 0x01, 0x02}); // username/password
        } else {
            out.write(new byte[]{0x05, 0x01, 0x00}); // no auth
        }

        int version = in.read();
        int method = in.read();
        if (version != 0x05 || (method != 0x00 && method != 0x02)) return false;

        // auth if needed
        if (method == 0x02) {
            byte[] user = proxyAuth.username.getBytes(StandardCharsets.UTF_8);
            byte[] pass = proxyAuth.password.getBytes(StandardCharsets.UTF_8);
            out.write(new byte[]{0x01, (byte) user.length});
            out.write(user);
            out.write((byte) pass.length);
            out.write(pass);
            if (in.read() != 0x01 || in.read() != 0x00) return false;
        }

        String host = "www.google.com";
        int port = 443;
        out.write(new byte[]{0x05, 0x01, 0x00, 0x03, (byte) host.length()});
        out.write(host.getBytes(StandardCharsets.UTF_8));
        out.write(new byte[]{(byte) (port >> 8), (byte) port});

        byte[] response = new byte[10];
        if (in.read(response) != 10 || response[1] != 0x00) return false;

        // SSL handshake
        SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        SSLSocket sslSocket = (SSLSocket) factory.createSocket(socket, host, port, true);
        sslSocket.startHandshake();

        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(sslSocket.getOutputStream(), StandardCharsets.UTF_8));
        BufferedReader reader = new BufferedReader(new InputStreamReader(sslSocket.getInputStream(), StandardCharsets.UTF_8));

        writer.write("GET / HTTP/1.1\r\n");
        writer.write("Host: www.google.com\r\n");
        writer.write("Connection: close\r\n\r\n");
        writer.flush();

        String line;
        while ((line = reader.readLine()) != null) {
            if (line.contains("200 OK") || line.contains("301 Moved")) return true;
        }

        return false;
    }

    public static void testProxyLatency(String proxyStr, LatencyCallback latencyCallback, SpeedTestCallback speedCallback) {
        new AsyncTask<Void, Void, Long>() {
            @Override
            protected Long doInBackground(Void... voids) {
                ProxyAuth proxyAuth = parseProxy(proxyStr);
                return testSyncLatency(proxyAuth);
            }

            @Override
            protected void onPostExecute(Long latency) {
                if (latencyCallback != null) {
                    latencyCallback.onLatencyMeasured(proxyStr, latency);
                }
            }
        }.execute();
    }
}
