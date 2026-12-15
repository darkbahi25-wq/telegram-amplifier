package org.telegram.ui.Components;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.webrtc.audio.MicAmplifier;

/**
 * Floating "AMP" button plus the AMPLIFIER panel of a group call screen.
 *
 * The panel only edits {@link MicAmplifier}'s settings: the actual processing
 * happens on the recorder thread, on the samples that are about to be sent.
 */
public class AmplifierOverlay {

    private static final String OVERLAY_TAG = "telegramAmplifierOverlay";
    private static final String PREFS = "amplifier";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_GAIN = "gain";
    private static final String KEY_BASS = "bass";
    private static final String KEY_LOUDNESS = "loudness";

    private static final int ACCENT = 0xFF3390EC;
    private static final int CARD_BG = 0xF21C1C1E;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int TEXT_DIM = 0xFF8A8A8E;

    private final Context context;
    private final SharedPreferences prefs;

    private FrameLayout overlay;
    private View scrim;
    private LinearLayout panel;
    private TextView powerView;
    private TextView gainValue;
    private TextView bassValue;
    private TextView loudnessValue;
    private SeekBar gainBar;
    private SeekBar bassBar;
    private SeekBar loudnessBar;
    private LevelView levelView;
    private LinearLayout slidersBox;

    private boolean ticking;

    private final Runnable meterRunnable = new Runnable() {
        @Override
        public void run() {
            if (levelView == null) {
                ticking = false;
                return;
            }
            if (panel == null || panel.getVisibility() != View.VISIBLE || !overlay.isAttachedToWindow()) {
                ticking = false;
                return;
            }
            levelView.setLevel(MicAmplifier.isEnabled() ? MicAmplifier.getPeakLevel() : 0f);
            AndroidUtilities.runOnUIThread(this, 100);
        }
    };

    /** Adds the button to a call screen's root view; safe to call more than once. */
    public static void attach(ViewGroup parent) {
        if (parent == null) {
            return;
        }
        for (int i = 0; i < parent.getChildCount(); i++) {
            final View child = parent.getChildAt(i);
            if (OVERLAY_TAG.equals(child.getTag())) {
                return;
            }
        }
        try {
            new AmplifierOverlay(parent.getContext(), parent);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private AmplifierOverlay(Context context, ViewGroup parent) {
        this.context = context;
        this.prefs = ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        overlay = new FrameLayout(context);
        overlay.setTag(OVERLAY_TAG);
        parent.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrim = new View(context);
        scrim.setBackgroundColor(0x99000000);
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closePanel();
            }
        });
        overlay.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        buildPanel();
        buildFab();
        loadSettings();
    }

    // ---- views

    private void buildFab() {
        final TextView fab = new TextView(context);
        fab.setText("AMP");
        fab.setTextColor(Color.WHITE);
        fab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        fab.setTypeface(Typeface.DEFAULT_BOLD);
        fab.setGravity(Gravity.CENTER);
        fab.setLetterSpacing(0.04f);
        fab.setBackground(roundRect(ACCENT, 26, 0, 0));
        fab.setElevation(AndroidUtilities.dp(6));
        fab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPanel();
            }
        });
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(AndroidUtilities.dp(56), AndroidUtilities.dp(56), Gravity.BOTTOM | Gravity.END);
        lp.rightMargin = AndroidUtilities.dp(14);
        lp.bottomMargin = AndroidUtilities.dp(240);
        overlay.addView(fab, lp);
    }

    private void buildPanel() {
        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(roundRect(CARD_BG, 18, AndroidUtilities.dp(1), 0x33FFFFFF));
        panel.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(14), AndroidUtilities.dp(18), AndroidUtilities.dp(14));
        panel.setVisibility(View.GONE);
        panel.setClickable(true);

        int width = Math.min(AndroidUtilities.dp(360), context.getResources().getDisplayMetrics().widthPixels - AndroidUtilities.dp(40));
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.max(width, AndroidUtilities.dp(240)), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        overlay.addView(panel, lp);

        // Header: title + close
        final LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView title = new TextView(context);
        title.setText("AMPLIFIER");
        title.setTextColor(TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.12f);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView close = new TextView(context);
        close.setText("×");
        close.setTextColor(TEXT_DIM);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closePanel();
            }
        });
        header.addView(close, new LinearLayout.LayoutParams(AndroidUtilities.dp(36), AndroidUtilities.dp(36)));

        final TextView subtitle = new TextView(context);
        subtitle.setText("Mic boost for this call — everyone in the call hears it");
        subtitle.setTextColor(TEXT_DIM);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        panel.addView(subtitle, marginTop(-AndroidUtilities.dp(4), AndroidUtilities.dp(6)));

        // Power pill
        final LinearLayout powerRow = new LinearLayout(context);
        powerRow.setOrientation(LinearLayout.HORIZONTAL);
        powerRow.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(powerRow, marginTop(0, AndroidUtilities.dp(12)));

        final TextView powerLabel = new TextView(context);
        powerLabel.setText("Power");
        powerLabel.setTextColor(TEXT);
        powerLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        powerRow.addView(powerLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        powerView = new TextView(context);
        powerView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        powerView.setTypeface(Typeface.DEFAULT_BOLD);
        powerView.setGravity(Gravity.CENTER);
        powerView.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(6), AndroidUtilities.dp(16), AndroidUtilities.dp(6));
        powerView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final boolean on = !MicAmplifier.isEnabled();
                MicAmplifier.setEnabled(on);
                prefs.edit().putBoolean(KEY_ENABLED, on).apply();
                updatePowerUi();
            }
        });
        powerRow.addView(powerView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        slidersBox = new LinearLayout(context);
        slidersBox.setOrientation(LinearLayout.VERTICAL);
        panel.addView(slidersBox, marginTop(0, AndroidUtilities.dp(6)));

        gainValue = new TextView(context);
        gainBar = addSlider("Gain", gainValue, 1000, gainValueListener);
        bassValue = new TextView(context);
        bassBar = addSlider("Bass", bassValue, 300, bassValueListener);
        loudnessValue = new TextView(context);
        loudnessBar = addSlider("Loudness", loudnessValue, 100, loudnessValueListener);

        // Live input meter
        final LinearLayout meterRow = new LinearLayout(context);
        meterRow.setOrientation(LinearLayout.HORIZONTAL);
        meterRow.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(meterRow, marginTop(AndroidUtilities.dp(10), AndroidUtilities.dp(4)));

        final TextView meterLabel = new TextView(context);
        meterLabel.setText("OUTPUT");
        meterLabel.setTextColor(TEXT_DIM);
        meterLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        meterLabel.setLetterSpacing(0.08f);
        meterRow.addView(meterLabel, new LinearLayout.LayoutParams(AndroidUtilities.dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));

        levelView = new LevelView(context);
        meterRow.addView(levelView, new LinearLayout.LayoutParams(0, AndroidUtilities.dp(8), 1f));

        // Reset
        final TextView reset = new TextView(context);
        reset.setText("RESET");
        reset.setTextColor(ACCENT);
        reset.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        reset.setTypeface(Typeface.DEFAULT_BOLD);
        reset.setLetterSpacing(0.08f);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(0, AndroidUtilities.dp(10), 0, 0);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                gainBar.setProgress(progressForGain(1f));
                bassBar.setProgress(progressForBass(0f));
                loudnessBar.setProgress(0);
            }
        });
        panel.addView(reset, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private SeekBar addSlider(String name, TextView valueView, int max, SeekBar.OnSeekBarChangeListener listener) {
        final LinearLayout labelRow = new LinearLayout(context);
        labelRow.setOrientation(LinearLayout.HORIZONTAL);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        slidersBox.addView(labelRow, marginTop(AndroidUtilities.dp(10), 0));

        final TextView label = new TextView(context);
        label.setText(name);
        label.setTextColor(TEXT);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        labelRow.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        valueView.setTextColor(ACCENT);
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        valueView.setTypeface(Typeface.DEFAULT_BOLD);
        labelRow.addView(valueView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final SeekBar bar = new SeekBar(context);
        bar.setMax(max);
        bar.setSplitTrack(false);
        bar.setPadding(0, 0, 0, 0);
        try {
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            bar.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        } catch (Throwable ignore) {
        }
        bar.setOnSeekBarChangeListener(listener);
        slidersBox.addView(bar, marginTop(AndroidUtilities.dp(2), 0));
        return bar;
    }

    private final SeekBar.OnSeekBarChangeListener gainValueListener = new SeekBar.OnSeekBarChangeListener() {
        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            final float gain = gainForProgress(progress);
            MicAmplifier.setGain(gain);
            gainValue.setText(String.format(java.util.Locale.US, "%.2f×", gain));
            if (fromUser) {
                prefs.edit().putFloat(KEY_GAIN, gain).apply();
            }
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    };

    private final SeekBar.OnSeekBarChangeListener bassValueListener = new SeekBar.OnSeekBarChangeListener() {
        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            final float db = bassForProgress(progress);
            MicAmplifier.setBass(db);
            bassValue.setText(String.format(java.util.Locale.US, "%+.0f dB", db));
            if (fromUser) {
                prefs.edit().putFloat(KEY_BASS, db).apply();
            }
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    };

    private final SeekBar.OnSeekBarChangeListener loudnessValueListener = new SeekBar.OnSeekBarChangeListener() {
        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            final float loudness = progress / 100f;
            MicAmplifier.setLoudness(loudness);
            loudnessValue.setText(String.format(java.util.Locale.US, "%d%%", progress));
            if (fromUser) {
                prefs.edit().putFloat(KEY_LOUDNESS, loudness).apply();
            }
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    };

    // ---- value mapping

    private static float gainForProgress(int progress) {
        final double ratio = MicAmplifier.GAIN_MAX / MicAmplifier.GAIN_MIN;
        return (float) (MicAmplifier.GAIN_MIN * Math.pow(ratio, progress / 1000.0));
    }

    private static int progressForGain(float gain) {
        if (gain < MicAmplifier.GAIN_MIN) {
            gain = MicAmplifier.GAIN_MIN;
        } else if (gain > MicAmplifier.GAIN_MAX) {
            gain = MicAmplifier.GAIN_MAX;
        }
        final double ratio = MicAmplifier.GAIN_MAX / MicAmplifier.GAIN_MIN;
        return (int) Math.round(1000.0 * Math.log(gain / MicAmplifier.GAIN_MIN) / Math.log(ratio));
    }

    private static float bassForProgress(int progress) {
        return MicAmplifier.BASS_MIN_DB + progress / 10f;
    }

    private static int progressForBass(float db) {
        if (db < MicAmplifier.BASS_MIN_DB) {
            db = MicAmplifier.BASS_MIN_DB;
        } else if (db > MicAmplifier.BASS_MAX_DB) {
            db = MicAmplifier.BASS_MAX_DB;
        }
        return Math.round((db - MicAmplifier.BASS_MIN_DB) * 10f);
    }

    // ---- state

    private void loadSettings() {
        final boolean enabled = prefs.getBoolean(KEY_ENABLED, false);
        final float gain = prefs.getFloat(KEY_GAIN, 1f);
        final float bass = prefs.getFloat(KEY_BASS, 0f);
        final float loudness = prefs.getFloat(KEY_LOUDNESS, 0f);

        MicAmplifier.setGain(gain);
        MicAmplifier.setBass(bass);
        MicAmplifier.setLoudness(loudness);
        MicAmplifier.setEnabled(enabled);

        gainBar.setProgress(progressForGain(gain));
        bassBar.setProgress(progressForBass(bass));
        loudnessBar.setProgress(Math.round(loudness * 100f));
        updatePowerUi();
    }

    private void updatePowerUi() {
        final boolean on = MicAmplifier.isEnabled();
        powerView.setText(on ? "ON" : "OFF");
        powerView.setTextColor(on ? Color.WHITE : TEXT_DIM);
        powerView.setBackground(roundRect(on ? ACCENT : 0x33FFFFFF, 14, 0, 0));
        slidersBox.setAlpha(on ? 1f : 0.45f);
    }

    private void openPanel() {
        scrim.setVisibility(View.VISIBLE);
        panel.setVisibility(View.VISIBLE);
        if (!ticking) {
            ticking = true;
            AndroidUtilities.runOnUIThread(meterRunnable, 100);
        }
    }

    private void closePanel() {
        scrim.setVisibility(View.GONE);
        panel.setVisibility(View.GONE);
    }

    // ---- helpers

    private static GradientDrawable roundRect(int color, int radiusDp, int strokeWidthPx, int strokeColor) {
        final GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        drawable.setCornerRadius(AndroidUtilities.dp(radiusDp));
        if (strokeWidthPx > 0) {
            drawable.setStroke(strokeWidthPx, strokeColor);
        }
        return drawable;
    }

    private static LinearLayout.LayoutParams marginTop(int top, int bottom) {
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        lp.bottomMargin = bottom;
        return lp;
    }

    private static class LevelView extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float level;

        LevelView(Context context) {
            super(context);
        }

        void setLevel(float value) {
            if (value < 0f) {
                value = 0f;
            } else if (value > 1f) {
                value = 1f;
            }
            if (Math.abs(value - level) > 0.01f) {
                level = value;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float r = getMeasuredHeight() / 2f;
            rect.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
            paint.setColor(0x33FFFFFF);
            canvas.drawRoundRect(rect, r, r, paint);
            if (level > 0.01f) {
                rect.right = Math.max(getMeasuredHeight(), getMeasuredWidth() * level);
                paint.setColor(level > 0.95f ? 0xFFFF5A5F : ACCENT);
                canvas.drawRoundRect(rect, r, r, paint);
            }
        }
    }
}
