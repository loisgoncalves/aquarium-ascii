package fr.aquarium.tv;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * L'aquarium en plein écran, lancé depuis l'accueil. OK : nourrir les poissons ; Haut / Bas :
 * ambiance (auto, jour, crépuscule, nuit) ; Gauche / Droite : l'heure ; Retour : quitter. La TV ne se met pas en veille tant
 * qu'il est à l'écran.
 */
public final class MainActivity extends Activity {
    private AquariumView view;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new AquariumView(this, false);
        setContentView(view);
        hideSystemUi();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        Aquarium app = view.app;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                if (event.getRepeatCount() == 0) {
                    synchronized (app) {
                        if (app.scene != null) app.feed();
                    }
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (event.getRepeatCount() == 0) {
                    synchronized (app) {
                        if (app.scene != null) app.cycleMode(keyCode == KeyEvent.KEYCODE_DPAD_UP ? 1 : -1);
                    }
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (event.getRepeatCount() == 0) {
                    boolean changed, on;
                    synchronized (app) {   // pendant le démarrage : passe l'animation
                        changed = app.toggleClock();
                        on = app.clock;
                    }
                    if (changed) {   // retenu pour la prochaine fois, et pour l'économiseur
                        getSharedPreferences(AquariumView.PREFS, MODE_PRIVATE).edit()
                                .putBoolean(AquariumView.PREF_CLOCK, on).apply();
                    }
                }
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }
}
