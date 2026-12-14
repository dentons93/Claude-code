package app.mediaremote;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Talks to the Media Remote program on the PC. Plain Java (no Android
 * classes) so it can be tested on a desktop JVM.
 */
public final class RemoteClient {
    public static final int DISCOVERY_PORT = 47913;
    public static final int DEFAULT_HTTP_PORT = 47914;
    static final String DISCOVER = "MEDIAREMOTE_DISCOVER_V1";
    static final String HERE = "MEDIAREMOTE_HERE_V1";

    /** Status code used when the PC could not be reached at all. */
    public static final int UNREACHABLE = -1;

    private RemoteClient() {}

    /** A PC found on the network. */
    public static final class Pc {
        public final String name;
        public final String host;
        public final int port;

        public Pc(String name, String host, int port) {
            this.name = name;
            this.host = host;
            this.port = port;
        }

        @Override
        public String toString() {
            return name + " (" + host + ")";
        }
    }

    /** Result of an HTTP call: status code (or UNREACHABLE) and body. */
    public static final class Result {
        public final int status;
        public final String body;

        Result(int status, String body) {
            this.status = status;
            this.body = body;
        }

        public boolean ok() {
            return status == 200;
        }

        /** The "error" message the PC sent, or null. */
        public String error() {
            return jsonString(body, "error");
        }
    }

    // ---------------------------------------------------------------- discovery

    /** Broadcasts a "where are you?" packet and collects the PCs that answer. */
    public static List<Pc> discover(int timeoutMs) throws IOException {
        List<Pc> found = new ArrayList<Pc>();
        Set<String> seen = new LinkedHashSet<String>();
        DatagramSocket s = new DatagramSocket();
        try {
            s.setBroadcast(true);
            s.setSoTimeout(150);
            byte[] msg = DISCOVER.getBytes("UTF-8");
            List<InetAddress> targets = broadcastTargets();
            long start = System.currentTimeMillis();
            long deadline = start + timeoutMs;
            int sends = 0;
            byte[] buf = new byte[512];
            while (System.currentTimeMillis() < deadline) {
                // send at t=0 and again halfway, in case a packet is lost
                long elapsed = System.currentTimeMillis() - start;
                if ((sends == 0) || (sends == 1 && elapsed > timeoutMs / 2)) {
                    for (InetAddress t : targets) {
                        try {
                            s.send(new DatagramPacket(msg, msg.length, t, DISCOVERY_PORT));
                        } catch (IOException ignored) {
                            // one interface failing must not stop the others
                        }
                    }
                    sends++;
                }
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try {
                    s.receive(p);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                String text = new String(p.getData(), 0, p.getLength(), "UTF-8");
                String[] lines = text.split("\n");
                if (lines.length < 3 || !HERE.equals(lines[0].trim())) {
                    continue;
                }
                String host = p.getAddress().getHostAddress();
                if (!seen.add(host)) {
                    continue;
                }
                int port = DEFAULT_HTTP_PORT;
                try {
                    port = Integer.parseInt(lines[2].trim());
                } catch (NumberFormatException ignored) {
                }
                found.add(new Pc(lines[1].trim(), host, port));
            }
        } finally {
            s.close();
        }
        return found;
    }

    static List<InetAddress> broadcastTargets() {
        List<InetAddress> out = new ArrayList<InetAddress>();
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                try {
                    if (!ni.isUp() || ni.isLoopback()) {
                        continue;
                    }
                } catch (IOException e) {
                    continue;
                }
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress b = ia.getBroadcast();
                    if (b instanceof Inet4Address && !out.contains(b)) {
                        out.add(b);
                    }
                }
            }
        } catch (IOException ignored) {
        }
        try {
            InetAddress all = InetAddress.getByName("255.255.255.255");
            if (!out.contains(all)) {
                out.add(all);
            }
        } catch (IOException ignored) {
        }
        return out;
    }

    // ---------------------------------------------------------------- HTTP API

    public static Result info(String host, int port) {
        return call("GET", host, port, "/api/info", null);
    }

    public static Result auth(String host, int port, String pin) {
        return call("POST", host, port, "/api/auth", pin);
    }

    public static Result key(String host, int port, String pin, String key) {
        String q;
        try {
            q = URLEncoder.encode(key, "UTF-8");
        } catch (IOException e) {
            q = key;
        }
        return call("POST", host, port, "/api/key?k=" + q, pin);
    }

    static Result call(String method, String host, int port, String path, String pin) {
        HttpURLConnection c = null;
        try {
            String h = host.indexOf(':') >= 0 ? "[" + host + "]" : host;
            URL url = new URL("http://" + h + ":" + port + path);
            c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(2000);
            c.setReadTimeout(3000);
            c.setUseCaches(false);
            c.setRequestMethod(method);
            if (pin != null) {
                c.setRequestProperty("X-Pin", pin);
            }
            if ("POST".equals(method)) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(0);
                OutputStream os = c.getOutputStream();
                os.close();
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Result(code, readAll(in));
        } catch (IOException e) {
            return new Result(UNREACHABLE, null);
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    static String readAll(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[1024];
            int n;
            while ((n = in.read(b)) > 0) {
                bo.write(b, 0, n);
            }
            return bo.toString("UTF-8");
        } finally {
            in.close();
        }
    }

    /** Reads one string field from a small flat JSON object. */
    static String jsonString(String json, String field) {
        if (json == null) {
            return null;
        }
        Matcher m = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        if (!m.find()) {
            return null;
        }
        String s = m.group(1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch != '\\' || i + 1 >= s.length()) {
                sb.append(ch);
                continue;
            }
            char e = s.charAt(++i);
            switch (e) {
                case 'n': sb.append('\n'); break;
                case 't': sb.append('\t'); break;
                case 'r': sb.append('\r'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'u':
                    if (i + 5 <= s.length()) {
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (RuntimeException ex) {
                            sb.append('u');
                        }
                    } else {
                        sb.append('u');
                    }
                    break;
                default: sb.append(e);
            }
        }
        return sb.toString();
    }
}
