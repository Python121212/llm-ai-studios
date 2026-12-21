package com.llmaistudios.app;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.FrameLayout;

/**
 * Placeholder launcher screen: a blank white surface.
 *
 * Deliberately dependency-free so the build pipeline (aapt2 + ecj + d8 +
 * apksigner) stays small and reproducible. Replace this file with the real
 * UI when the app content lands.
 */
public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);
    }
}
