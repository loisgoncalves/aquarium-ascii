package fr.aquarium.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

/**
 * Surface plein écran animée par son propre fil : 30 images par seconde au plus, et rien du tout
 * quand l'aquarium n'est plus à l'écran (la surface est détruite, le fil s'arrête).
 */
final class AquariumView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    static final int FPS = 30;
    static final int COLS = 140;   // colonnes visées, comme sur Windows

    final Aquarium app;
    private final Renderer renderer = new Renderer(COLS);
    private final ClockOverlay clock = new ClockOverlay();
    static final String PREFS = "aquarium", PREF_CLOCK = "horloge";
    private Thread thread;
    private volatile boolean running;
    private int width, height;
    /** true : écrit dans le journal (logcat, étiquette Aquarium) le temps de calcul et de dessin. */
    static final boolean PROFILE = false;
    private long profSim, profDraw, profPost;
    private int profN;

    AquariumView(Context ctx, boolean saver) {
        super(ctx);
        app = new Aquarium(saver, null);
        app.clock = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PREF_CLOCK, true);
        getHolder().addCallback(this);
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        synchronized (app) {
            if (w != width || h != height) {
                width = w;
                height = h;
                renderer.setup(w, h);
                clock.setup(w, h);
                app.build(renderer.cols, renderer.rows, renderer.aspect());
            }
        }
        if (!running) {
            running = true;
            thread = new Thread(this, "aquarium");
            thread.start();
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        running = false;
        Thread t = thread;
        thread = null;
        if (t != null) {
            t.interrupt();
            try {
                t.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public void run() {
        final long frameNs = 1_000_000_000L / FPS;
        long last = System.nanoTime();
        long next = last;
        SurfaceHolder holder = getHolder();
        while (running) {
            long now = System.nanoTime();
            double dt = Math.min((now - last) / 1e9, 0.1);
            last = now;
            Canvas c;
            try {
                c = holder.lockHardwareCanvas();
            } catch (RuntimeException e) {
                c = null;
            }
            if (c != null) {
                long p0 = System.nanoTime(), p1, p2;
                try {
                    synchronized (app) {
                        app.step(dt);
                        app.frame();
                        p1 = System.nanoTime();
                        renderer.draw(c, app.grid, app.bgTop, app.bgBot, app.cover, Aquarium.TERM_BG);
                        if (app.clock && app.bootDone()) {
                            clock.draw(c, app.env.glow(), dt);
                        } else {
                            clock.hide();
                        }
                    }
                } finally {
                    p2 = System.nanoTime();
                    try {
                        holder.unlockCanvasAndPost(c);
                    } catch (RuntimeException ignored) {
                        // la surface vient de disparaître
                    }
                }
                if (PROFILE) {
                    long p3 = System.nanoTime();
                    profSim += p1 - p0;
                    profDraw += p2 - p1;
                    profPost += p3 - p2;
                    if (++profN == 150) {
                        android.util.Log.i("Aquarium", String.format(java.util.Locale.ROOT,
                                "calcul %.2f ms, dessin %.2f ms, envoi %.2f ms, appels %d",
                                profSim / 1e6 / profN, profDraw / 1e6 / profN, profPost / 1e6 / profN,
                                renderer.calls));
                        profSim = profDraw = profPost = 0;
                        profN = 0;
                    }
                }
            }
            next += frameNs;
            long wait = next - System.nanoTime();
            if (wait > 0) {
                try {
                    Thread.sleep(wait / 1_000_000L, (int) (wait % 1_000_000L));
                } catch (InterruptedException e) {
                    return;
                }
            } else {
                next = System.nanoTime();   // en retard : on ne cherche pas à rattraper
            }
        }
    }
}
