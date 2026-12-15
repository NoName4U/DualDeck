package com.winlator.core;

import android.content.res.Resources;

public class UnitUtils {
    public static float dpToPx(float dp) {
        return dp * Resources.getSystem().getDisplayMetrics().density;
    }
}
