package fr.aquarium.tv;

import android.service.dreams.DreamService;

/**
 * L'aquarium comme économiseur d'écran : Paramètres > Préférences de l'appareil > Économiseur
 * d'écran. La moindre touche le ferme.
 */
public final class AquariumDream extends DreamService {
    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(true);
        setContentView(new AquariumView(this, true));
    }
}
