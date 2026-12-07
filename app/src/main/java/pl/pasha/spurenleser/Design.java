package pl.pasha.spurenleser;

import android.content.Context;
import android.util.TypedValue;

public final class Design {
    private Design() {
    }

    public static int color(Context context, int themeAttribute) {
        TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(themeAttribute, value, true)) {
            throw new IllegalArgumentException("Theme attribute is not defined");
        }
        if (value.resourceId != 0) {
            return context.getResources().getColor(value.resourceId, context.getTheme());
        }
        return value.data;
    }

    public static int primary(Context context) {
        return color(context, androidx.appcompat.R.attr.colorPrimary);
    }

    public static int onSurface(Context context) {
        return color(context, com.google.android.material.R.attr.colorOnSurface);
    }

    public static int surface(Context context) {
        return color(context, com.google.android.material.R.attr.colorSurface);
    }

    public static int error(Context context) {
        return color(context, androidx.appcompat.R.attr.colorError);
    }
}
