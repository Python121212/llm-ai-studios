package com.llmaistudios.app;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;

/** Small view/formatting helpers shared by the chat screen. */
final class Ui {

    private Ui() {
    }

    static int dp(Context context, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }

    /**
     * Very small subset of Markdown used by the mock assistant: {@code **bold**}
     * and {@code `inline code`}. Anything else is shown verbatim, which keeps the
     * text honest — no surprises from a half-implemented renderer.
     */
    static CharSequence rich(Context context, String raw) {
        if (raw == null) {
            return "";
        }
        SpannableStringBuilder out = new SpannableStringBuilder();
        int colorCode = context.getResources().getColor(R.color.accent);
        boolean bold = false;
        int i = 0;
        while (i < raw.length()) {
            if (raw.startsWith("**", i)) {
                bold = !bold;
                i += 2;
                continue;
            }
            if (raw.charAt(i) == '`') {
                int end = raw.indexOf('`', i + 1);
                if (end > i) {
                    int start = out.length();
                    out.append(raw, i + 1, end);
                    out.setSpan(new TypefaceSpan("monospace"), start, out.length(),
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(colorCode), start, out.length(),
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            int next = i;
            while (next < raw.length()
                    && !raw.startsWith("**", next)
                    && raw.charAt(next) != '`') {
                next++;
            }
            int start = out.length();
            out.append(raw, i, next);
            if (bold && out.length() > start) {
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            i = next;
        }
        return out;
    }
}
