package de.notizen;
import org.json.*;
/* EN: Gives the tests access to package-private methods. | DE: Gibt den Tests Zugang zu paketinternen Methoden. | FR : Donne aux tests accès aux méthodes internes du paquet. */
public class TestZugang {
    public static String gleich(Sync a, Sync b, Core ca, Core cb) throws Exception {
        JSONObject x = a.heads(ca.obj("peers").getJSONObject(cb.dev())), y = b.heads(cb.obj("peers").getJSONObject(ca.dev()));
        return Sync.digest(x).equals(Sync.digest(y)) ? "" : x + " / " + y;
    }
    public static void tausch(Sync a, Sync b, Core ca, Core cb) throws Exception {
        JSONObject pa = new JSONObject().put("dev", ca.dev()).put("uid", ca.uid()), pb = new JSONObject().put("dev", cb.dev()).put("uid", cb.uid());
        a.accept(pb, b.missing(pa, a.heads(pb)));
        b.accept(pa, a.missing(pb, b.heads(pa)));
        if (!Sync.digest(a.heads(pb)).equals(Sync.digest(b.heads(pa)))) throw new Exception("nach dem Tausch nicht gleich");
    }
}
