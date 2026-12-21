package com.llmaistudios.app;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Chat screen, built with plain framework widgets (no AndroidX, no Material
 * Components) so it stays small and builds with the toolchain in scripts/.
 */
public class MainActivity extends Activity {

    private static final float BUBBLE_MAX_WIDTH_RATIO = 0.78f;

    private ScrollView stream;
    private LinearLayout thread;
    private EditText input;
    private ImageButton send;

    private View emptyState;
    private View typingRow;
    private final List<ObjectAnimator> dotAnimations = new ArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MockReplies replies = new MockReplies();

    private int replyGeneration;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        stream = (ScrollView) findViewById(R.id.stream);
        thread = (LinearLayout) findViewById(R.id.thread);
        input = (EditText) findViewById(R.id.input);
        send = (ImageButton) findViewById(R.id.send);

        configureSystemBars();

        send.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            submit();
        });

        findViewById(R.id.new_chat).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            startNewChat();
        });

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateSendState();
            }
        });

        // Keep the newest bubble visible when the keyboard opens or closes.
        stream.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (bottom < oldBottom) {
                    scrollToBottom();
                }
            }
        });

        updateSendState();
        showEmptyState();
    }

    // ------------------------------------------------------------------ theme ---

    private void configureSystemBars() {
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int background = getResources().getColor(R.color.app_background);

        Window window = getWindow();
        window.setStatusBarColor(background);
        window.setNavigationBarColor(background);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            window.getDecorView().setSystemUiVisibility(dark ? 0 : flags);
        }
    }

    // ------------------------------------------------------------- empty state ---

    private void showEmptyState() {
        LayoutInflater inflater = LayoutInflater.from(this);
        emptyState = inflater.inflate(R.layout.view_empty, thread, false);
        LinearLayout chips = (LinearLayout) emptyState.findViewById(R.id.chips);

        String[] suggestions = getResources().getStringArray(R.array.suggestions);
        LinearLayout row = null;
        for (int i = 0; i < suggestions.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                rowParams.topMargin = Ui.dp(this, 4);
                chips.addView(row, rowParams);
            }

            final String suggestion = suggestions[i];
            TextView chip = (TextView) inflater.inflate(R.layout.view_chip, row, false);
            chip.setText(suggestion);
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                input.setText(suggestion);
                input.setSelection(input.getText().length());
                submit();
            });

            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            int gap = Ui.dp(this, 4);
            chipParams.leftMargin = gap;
            chipParams.rightMargin = gap;
            chipParams.bottomMargin = gap;
            row.addView(chip, chipParams);
        }

        thread.addView(emptyState);
    }

    private void hideEmptyState() {
        if (emptyState != null) {
            thread.removeView(emptyState);
            emptyState = null;
        }
    }

    // ---------------------------------------------------------------- messages ---

    private void submit() {
        if (busy) {
            return;
        }
        String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }

        hideEmptyState();
        addBubble(Ui.rich(this, text), true);

        input.setText("");
        updateSendState();

        busy = true;
        updateSendState();
        scheduleReply();
    }

    private void scheduleReply() {
        final int generation = ++replyGeneration;
        handler.postDelayed(() -> {
            if (generation != replyGeneration) {
                return;
            }
            showTyping();
        }, 280);
        handler.postDelayed(() -> {
            if (generation != replyGeneration) {
                return;
            }
            removeTyping();
            addBubble(Ui.rich(this, replies.next()), false);
            busy = false;
            updateSendState();
        }, 1400 + (long) (Math.random() * 800));
    }

    private View addBubble(CharSequence text, boolean fromUser) {
        LayoutInflater inflater = LayoutInflater.from(this);
        LinearLayout row = (LinearLayout) inflater.inflate(R.layout.item_message, thread, false);
        FrameLayout avatar = (FrameLayout) row.findViewById(R.id.avatar);
        TextView bubble = (TextView) row.findViewById(R.id.bubble);

        bubble.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels
                * BUBBLE_MAX_WIDTH_RATIO));
        bubble.setText(text);

        if (fromUser) {
            row.setGravity(Gravity.END);
            avatar.setVisibility(View.GONE);
            bubble.setBackgroundResource(R.drawable.bg_bubble_user);
            bubble.setTextColor(getResources().getColor(R.color.on_accent));
        } else {
            row.setGravity(Gravity.START);
            bubble.setTextColor(getResources().getColor(R.color.text_primary));
        }

        final String plain = text.toString();
        bubble.setOnLongClickListener(v -> {
            copyToClipboard(plain);
            return true;
        });

        row.setAlpha(0f);
        thread.addView(row);
        row.animate().alpha(1f).setDuration(160).start();
        scrollToBottom();
        return row;
    }

    private void showTyping() {
        if (typingRow != null) {
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(this);
        typingRow = inflater.inflate(R.layout.item_typing, thread, false);
        thread.addView(typingRow);
        animateDots(typingRow);
        scrollToBottom();
    }

    private void removeTyping() {
        for (ObjectAnimator animator : dotAnimations) {
            animator.cancel();
        }
        dotAnimations.clear();
        if (typingRow != null) {
            thread.removeView(typingRow);
            typingRow = null;
        }
    }

    private void animateDots(View root) {
        View[] dots = {
                root.findViewById(R.id.dot1),
                root.findViewById(R.id.dot2),
                root.findViewById(R.id.dot3),
        };
        for (int i = 0; i < dots.length; i++) {
            ObjectAnimator animator = ObjectAnimator.ofFloat(dots[i], "alpha", 0.25f, 1f);
            animator.setDuration(520);
            animator.setStartDelay(i * 130L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setRepeatMode(ValueAnimator.REVERSE);
            animator.start();
            dotAnimations.add(animator);
        }
    }

    private void startNewChat() {
        replyGeneration++;
        handler.removeCallbacksAndMessages(null);
        removeTyping();
        thread.removeAllViews();
        emptyState = null;
        busy = false;
        input.setText("");
        updateSendState();
        replies.reset();
        showEmptyState();
        stream.post(() -> stream.fullScroll(View.FOCUS_UP));
    }

    // ------------------------------------------------------------------ helpers ---

    private void updateSendState() {
        boolean ready = !busy && input.getText().toString().trim().length() > 0;
        send.setEnabled(ready);
        send.setAlpha(ready ? 1f : 0.32f);
    }

    private void scrollToBottom() {
        stream.post(() -> stream.fullScroll(View.FOCUS_DOWN));
    }

    private void copyToClipboard(String text) {
        ClipboardManager manager =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (manager != null) {
            manager.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text));
        }
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        removeTyping();
        super.onDestroy();
    }
}
