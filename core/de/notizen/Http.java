package de.notizen;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * EN: Small HTTP server without dependencies; the same on Android and Linux. One request per connection, home network addresses only.
 * DE: Kleiner HTTP-Server ohne Abhängigkeiten; gleich auf Android und Linux. Eine Anfrage je Verbindung, nur Heimnetz-Adressen.
 * FR: Petit serveur HTTP sans dépendances, identique sur Android et Linux. Une requête par connexion, adresses du réseau domestique
 *     uniquement.
 */
public class Http {
    public static class Req {
        public String method, path, host;
        public Map<String, String> query = new HashMap<>(), head = new HashMap<>();
        public InetAddress from;
        InputStream in;
        long length;
        /**
         * EN: Reads the body; call only after checking permissions. More than max bytes is an error.
         * DE: Liest den Inhalt; erst nach der Rechteprüfung aufrufen. Mehr als max Bytes ist ein Fehler.
         * FR: Lit le corps ; à appeler seulement après le contrôle des droits. Plus de max octets est une erreur.
         */
        public byte[] body(int max) throws IOException {
            if (length > max) throw new Err(413, "zu gross");
            byte[] b = new byte[(int) length];
            new DataInputStream(in).readFully(b);
            length = 0;
            return b;
        }
        /**
         * EN: Body as a stream, limited to its announced length.
         * DE: Inhalt als Datenstrom, begrenzt auf die angekündigte Länge.
         * FR: Corps sous forme de flux, limité à la longueur annoncée.
         */
        public InputStream stream() {
            return new InputStream() {
                public int read() throws IOException { byte[] b = new byte[1]; return read(b, 0, 1) < 0 ? -1 : b[0] & 255; }
                public int read(byte[] b, int o, int n) throws IOException {
                    if (length <= 0) return -1;
                    int k = in.read(b, o, (int) Math.min(n, length));
                    if (k > 0) length -= k;
                    return k;
                }
            };
        }
        /**
         * EN: Value of a cookie or null.
         * DE: Wert eines Cookies oder null.
         * FR: Valeur d'un cookie ou null.
         */
        public String cookie(String name) {
            for (String c : head.getOrDefault("cookie", "").split(";\\s*")) if (c.startsWith(name + "=")) return c.substring(name.length() + 1);
            return null;
        }
    }

    public interface Writer { void write(OutputStream o) throws Exception; }

    public static class Res {
        public int code = 200;
        public String type = "application/json; charset=utf-8";
        public byte[] body = new byte[0];
        public Writer writer;
        public Map<String, String> head = new LinkedHashMap<>();
        public Res() { }
        public Res(String type, byte[] b) { this.type = type; body = b; }
    }

    public static class Err extends IOException {
        public final int code;
        public Err(int c, String m) { super(m); code = c; }
    }

    public interface Handler { Res handle(Req q) throws Exception; }

    final ServerSocket ss;
    final Handler h;
    final ThreadPoolExecutor pool = new ThreadPoolExecutor(0, 64, 20, TimeUnit.SECONDS, new SynchronousQueue<>(), r -> { Thread t = new Thread(r, "http"); t.setDaemon(true); return t; });

    /**
     * EN: Opens the port and answers in background threads. If the port is taken, the next free one is used.
     * DE: Öffnet den Port und antwortet in Hintergrund-Threads. Ist der Port belegt, wird der nächste freie genommen.
     * FR: Ouvre le port et répond dans des fils d'arrière-plan. Si le port est occupé, le prochain libre est utilisé.
     */
    public Http(int port, Handler h) throws IOException {
        this.h = h;
        ServerSocket s = null;
        for (int i = 0; s == null; i++) {
            ServerSocket t = new ServerSocket();
            t.setReuseAddress(true);
            try { t.bind(new InetSocketAddress("0.0.0.0", port + i), 50); s = t; }
            catch (IOException e) { t.close(); if (i > 20) throw e; }
        }
        ss = s;
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try {
                    Socket c = ss.accept();
                    try { pool.execute(() -> serve(c)); } catch (RejectedExecutionException e) { c.close(); }
                } catch (IOException e) { if (ss.isClosed()) return; try { Thread.sleep(100); } catch (InterruptedException x) { return; } }
            }
        }, "http-accept");
        t.start();
    }

    public int port() { return ss.getLocalPort(); }
    public void close() throws IOException { ss.close(); }

    /**
     * EN: Reads one header line with a length limit.
     * DE: Liest eine Kopfzeile mit Längengrenze.
     * FR: Lit une ligne d'en-tête avec limite de longueur.
     */
    static String line(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) return null;
            if (c != '\r') b.append((char) c);
            if (b.length() > 16000) throw new Err(431, "Kopf zu lang");
        }
        return b.toString();
    }

    /**
     * EN: Reads one request, passes it to the handler and writes the answer.
     * DE: Liest eine Anfrage, gibt sie weiter und schreibt die Antwort.
     * FR: Lit une requête, la transmet et écrit la réponse.
     */
    void serve(Socket c) {
        try (Socket s = c) {
            s.setSoTimeout(30000); s.setTcpNoDelay(true);
            InetAddress a = s.getInetAddress();
            // EN: home network only
            // DE: nur Heimnetz
            // FR: réseau domestique uniquement
            if (!(a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress())) return;
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = new BufferedOutputStream(s.getOutputStream(), 65536);
            String l = line(in);
            if (l == null) return;
            String[] p = l.split(" ");
            if (p.length < 3) return;
            Req q = new Req();
            q.method = p[0]; q.from = a; q.in = in;
            int n = 0;
            for (String z; (z = line(in)) != null && !z.isEmpty(); ) {
                int k = z.indexOf(':');
                if (k > 0) q.head.put(z.substring(0, k).trim().toLowerCase(Locale.ROOT), z.substring(k + 1).trim());
                if (++n > 100) return;
            }
            Res r;
            try {
                int k = p[1].indexOf('?');
                q.path = URLDecoder.decode(k < 0 ? p[1] : p[1].substring(0, k), "UTF-8");
                if (k >= 0) for (String kv : p[1].substring(k + 1).split("&")) {
                    int e = kv.indexOf('=');
                    if (e > 0) q.query.put(URLDecoder.decode(kv.substring(0, e), "UTF-8"), URLDecoder.decode(kv.substring(e + 1), "UTF-8"));
                }
                q.host = q.head.getOrDefault("host", "");
                q.length = Long.parseLong(q.head.getOrDefault("content-length", "0"));
                if (q.length < 0) throw new Err(400, "Laenge");
                if ("100-continue".equalsIgnoreCase(q.head.get("expect"))) { out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes()); out.flush(); }
                r = h.handle(q);
            } catch (Exception e) { r = error(e); }
            boolean head = q.method.equals("HEAD");
            StringBuilder b = new StringBuilder("HTTP/1.1 " + r.code + " " + (r.code < 400 ? "OK" : "Fehler") + "\r\nContent-Type: " + r.type + "\r\nConnection: close\r\nX-Content-Type-Options: nosniff\r\n");
            if (r.writer == null) b.append("Content-Length: ").append(r.body.length).append("\r\n");
            if (!r.head.containsKey("Cache-Control")) b.append("Cache-Control: no-store\r\n");
            for (Map.Entry<String, String> e : r.head.entrySet()) b.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            out.write(b.append("\r\n").toString().getBytes("UTF-8"));
            if (!head) { if (r.writer != null) r.writer.write(out); else out.write(r.body); }
            out.flush();
            // EN: Discard the rest of the request, otherwise a reset connection loses the answer
            // DE: Rest der Anfrage verwerfen, sonst geht die Antwort durch einen Verbindungsabbruch verloren
            // FR: Ignorer le reste de la requête, sinon une coupure ferait perdre la réponse
            s.shutdownOutput();
            if (q.length > 0) { s.setSoTimeout(1000); byte[] t = new byte[65536]; for (long m = Math.min(q.length, 100000000L); m > 0; ) { int k = in.read(t); if (k < 0) break; m -= k; } }
        } catch (Exception e) { /* connection gone | Verbindung weg | connexion perdue */ }
    }

    /**
     * EN: Turns an exception into an HTTP status and {"error": text}.
     * DE: Macht aus einer Ausnahme einen HTTP-Status und {"error": Text}.
     * FR: Transforme une exception en statut HTTP et {"error": texte}.
     */
    static Res error(Exception e) {
        Res r = new Res();
        r.code = e instanceof Err ? ((Err) e).code : e instanceof Sync.Refused ? ((Sync.Refused) e).code : e instanceof NoSuchElementException ? 404 : e instanceof Lock.Closed ? 423
                : e instanceof IllegalArgumentException || e instanceof org.json.JSONException ? 400 : 500;
        if (r.code == 500) e.printStackTrace();
        String m = e instanceof ConnectException || e instanceof SocketTimeoutException || e instanceof NoRouteToHostException ? "Das andere Gerät ist nicht erreichbar" : String.valueOf(e.getMessage());
        try { r.body = new org.json.JSONObject().put("error", m).toString().getBytes("UTF-8"); } catch (Exception x) { /* cannot fail | geht immer | ne peut échouer */ }
        return r;
    }
}
