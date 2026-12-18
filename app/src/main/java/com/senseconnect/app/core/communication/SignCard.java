package com.senseconnect.app.core.communication;

import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

/**
 * Represents a structured sign/gesture + text + speech communication card.
 */
public final class SignCard {

    @StringRes
    public final int titleRes;
    @StringRes
    public final int gestureCueRes;
    @StringRes
    public final int spokenPhraseRes;
    @DrawableRes
    public final int iconRes;

    public SignCard(
            @StringRes int titleRes,
            @StringRes int gestureCueRes,
            @StringRes int spokenPhraseRes,
            @DrawableRes int iconRes
    ) {
        this.titleRes = titleRes;
        this.gestureCueRes = gestureCueRes;
        this.spokenPhraseRes = spokenPhraseRes;
        this.iconRes = iconRes;
    }
}
