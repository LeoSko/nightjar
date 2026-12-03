package com.limelight.console;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.ui.ArtFit;

import java.util.function.Function;

/** A game card's art: the host's cover, or the title on the card's surface for a game with none to send. */
final class GameArt {
    /** A poster in grey: a game the host lists but has not installed. One filter for every such card, set at bind. */
    static final ColorMatrixColorFilter NOT_INSTALLED;

    static {
        ColorMatrix grey = new ColorMatrix();
        grey.setSaturation(0f);
        // A little darker too, so it sits back from the installed games around it.
        ColorMatrix dim = new ColorMatrix();
        dim.setScale(0.72f, 0.72f, 0.72f, 1f);
        grey.postConcat(dim);
        NOT_INSTALLED = new ColorMatrixColorFilter(grey);
    }

    private GameArt() {
    }

    /** {@code grey}: the game shows in grey ({@link #NOT_INSTALLED}). */
    static void bind(CoverLoaders covers, Function<String, ComputerDetails> hosts, GameCard card, ImageView image,
                     TextView imageText, boolean grey) {
        image.setImageTintList(null);
        // Set once here, never animated: the art that loads later is drawn through it.
        image.setColorFilter(grey ? NOT_INSTALLED : null);
        // A cover crops to fill its card, whatever its shape (ArtFit).
        ArtFit.reset(image);
        if (card.appId == 0) {
            // A game not added has no app id, so no cover the host can send: its title on the card's surface.
            image.setTag(null);
            com.limelight.grid.assets.CachedAppAssetLoader.clearBoundView(image);
            image.setImageDrawable(null);
            imageText.setText(card.title);
            imageText.setVisibility(View.VISIBLE);
        } else if (covers != null) {
            covers.bind(CoverLoaders.coverHost(hosts.apply(card.hostUuid), card.source), CoverLoaders.appOf(card.title, card.appId, card.source), image,
                    imageText);
        }
    }
}
