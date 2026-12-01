package id.autoscroll.app;

/** Konstanta Intent untuk komunikasi antar layanan. */
public final class ScrollControl {
    private ScrollControl() {}

    /** Broadcast: layanan kamera meminta scroll satu langkah. */
    public static final String ACTION_SCROLL = "id.autoscroll.app.ACTION_SCROLL";
    /** Broadcast: hentikan layanan kamera. */
    public static final String ACTION_STOP_SERVICE = "id.autoscroll.app.ACTION_STOP_SERVICE";
    /** Extra (int): jarak scroll dalam piksel. */
    public static final String EXTRA_DISTANCE_PX = "distance_px";
}
