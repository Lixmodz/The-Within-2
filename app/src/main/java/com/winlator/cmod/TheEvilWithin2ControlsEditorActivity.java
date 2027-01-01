package com.winlator.cmod;

import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.widget.ImageView;
import java.io.InputStream;
import java.io.IOException;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.widget.InputControlsView;

/** Minimal TEW2 touch-layout editor: drag controls and resize the selected item. */
public final class TheEvilWithin2ControlsEditorActivity extends AppCompatActivity {
    private ControlsProfile profile;
    private InputControlsView controlsView;
    private TextView selectedLabel;
    private SizeWheel sizeWheel;
    private SeekBar sizeSlider;
    private TextView sizeValue;
    private boolean syncingSizeSlider;
    private boolean updatingSizeSlider;

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        AppUtils.hideSystemUI(this);
        int profileId = getIntent().getIntExtra("profile_id", -1);
        profile = InputControlsManager.loadProfile(this, ControlsProfile.getProfileFile(this, profileId));
        if (profile == null) {
            Toast.makeText(this, "No se pudo cargar el perfil táctil.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        // This dedicated name prevents bundled default profiles from replacing
        // the user's saved TEW2 layout during future app-version migrations.
        profile.setName("control_the_evil2");
        profile.save();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        ImageView editorBackground = new ImageView(this);
        editorBackground.setScaleType(ImageView.ScaleType.CENTER_CROP);
        try (InputStream backgroundStream = getAssets().open("app_image/controls/fondo_editor.jpg")) {
            editorBackground.setImageDrawable(new BitmapDrawable(getResources(), BitmapFactory.decodeStream(backgroundStream)));
        } catch (IOException ignored) {
            // Keep a black fallback only if the supplied editor background is unavailable.
        }
        root.addView(editorBackground, new FrameLayout.LayoutParams(-1, -1));
        controlsView = new InputControlsView(this);
        controlsView.setEditMode(true);
        controlsView.setOverlayOpacity(1.0f);
        controlsView.setTranslucentEditBackground(false);
        root.addView(controlsView, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(5), dp(8), dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE6161920);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0xFF8E2429);
        bar.setBackground(bg);

        selectedLabel = new TextView(this);
        selectedLabel.setText("MOVER: arrastra · TAMAÑO");
        selectedLabel.setTextColor(Color.WHITE);
        selectedLabel.setTextSize(9);
        selectedLabel.setSingleLine(true);
        selectedLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        selectedLabel.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        selectedLabel.setPadding(dp(5), 0, dp(5), 0);
        bar.addView(selectedLabel, new LinearLayout.LayoutParams(0, -1, 1f));

        sizeValue = new TextView(this);
        sizeValue.setText("100%");
        sizeValue.setTextColor(Color.WHITE);
        sizeValue.setTextSize(10);
        sizeValue.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams valueLp = new LinearLayout.LayoutParams(dp(34), -1);
        valueLp.leftMargin = dp(4);
        bar.addView(sizeValue, valueLp);

        sizeWheel = new SizeWheel(this);
        sizeWheel.setScaleValue(1.0f);
        LinearLayout.LayoutParams wheelLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        wheelLp.leftMargin = dp(4);
        bar.addView(sizeWheel, wheelLp);
        sizeWheel.setOnScaleChanged(new ScaleChangedListener() {
            @Override public void onScaleChanged(float scale) {
                sizeValue.setText(Math.round(scale * 100f) + "%");
                com.winlator.cmod.inputcontrols.ControlElement element = controlsView.getSelectedElement();
                if (element == null) return;
                element.setScale(scale);
                controlsView.invalidate();
            }
            @Override public void onScaleFinished() {
                controlsView.saveProfileNow();
                if (profile != null && profile.isElementsLoaded()) profile.save();
                refreshSelection();
            }
        });
        Button save = makeButton("GUARDAR");
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(dp(58), dp(27));
        saveLp.leftMargin = dp(5);
        bar.addView(save, saveLp);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(dp(310), dp(42), Gravity.BOTTOM | Gravity.LEFT);
        barLp.leftMargin = dp(10);
        barLp.bottomMargin = dp(48);
        root.addView(bar, barLp);

        // Horizontal size slider: left reduces the selected control, right enlarges it.
        sizeSlider = new SeekBar(this);
        sizeSlider.setMax(245);
        sizeSlider.setProgress(45); // 55% minimum .. 300% maximum; 100% default.
        sizeSlider.setPadding(dp(12), 0, dp(12), 0);
        sizeSlider.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFB78A4B));
        sizeSlider.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFF1D3A0));
        GradientDrawable sliderBg = new GradientDrawable();
        sliderBg.setColor(0xE6161920);
        sliderBg.setCornerRadius(dp(14));
        sliderBg.setStroke(dp(1), 0xFF8E2429);
        FrameLayout sliderFrame = new FrameLayout(this);
        sliderFrame.setBackground(sliderBg);
        sliderFrame.addView(sizeSlider, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams sliderLp = new FrameLayout.LayoutParams(dp(310), dp(34), Gravity.BOTTOM | Gravity.LEFT);
        sliderLp.leftMargin = dp(10);
        sliderLp.bottomMargin = dp(8);
        root.addView(sliderFrame, sliderLp);
        sizeSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (syncingSizeSlider || !fromUser || controlsView == null) return;
                com.winlator.cmod.inputcontrols.ControlElement element = controlsView.getSelectedElement();
                if (element == null) return;
                float scale = 0.55f + progress / 100f;
                element.setScale(scale);
                sizeValue.setText(Math.round(scale * 100f) + "%");
                sizeWheel.setScaleValue(scale);
                controlsView.invalidate();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                controlsView.saveProfileNow();
                if (profile != null && profile.isElementsLoaded()) profile.save();
                refreshSelection();
            }
        });
        View.OnTouchListener dragBarListener = new View.OnTouchListener() {
            private float downRawX, downRawY;
            private int startX, startY;
            private boolean dragging;
            @Override public boolean onTouch(View view, MotionEvent event) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bar.getLayoutParams();
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    startX = bar.getLeft();
                    startY = bar.getTop();
                    dragging = false;
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    int dx = Math.round(event.getRawX() - downRawX);
                    int dy = Math.round(event.getRawY() - downRawY);
                    if (Math.abs(dx) + Math.abs(dy) > dp(3)) dragging = true;
                    if (dragging) {
                        int maxX = Math.max(dp(4), root.getWidth() - bar.getWidth() - dp(4));
                        int maxY = Math.max(dp(4), root.getHeight() - bar.getHeight() - dp(4));
                        lp.gravity = Gravity.TOP | Gravity.LEFT;
                        lp.leftMargin = Math.max(dp(4), Math.min(maxX, startX + dx));
                        lp.topMargin = Math.max(dp(4), Math.min(maxY, startY + dy));
                        lp.bottomMargin = 0;
                        bar.setLayoutParams(lp);
                    }
                    return true;
                }
                return true;
            }
        };
        selectedLabel.setOnTouchListener(dragBarListener);
        bar.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN ||
                event.getAction() == MotionEvent.ACTION_MOVE ||
                event.getAction() == MotionEvent.ACTION_UP) {
                return dragBarListener.onTouch(selectedLabel, event);
            }
            return false;
        });
        setContentView(root);

        controlsView.setOnEditSelectionChangedListener(this::refreshSelection);
        controlsView.post(() -> {
            if (!profile.isElementsLoaded()) profile.loadElements(controlsView);
            profile.setName("control_the_evil2");
            // Keep the PNG artwork's own silhouette and aspect ratio; never force
            // a generic circle/rectangle shape onto the supplied control images.
            controlsView.setProfile(profile);
            controlsView.setShowTouchscreenControls(true);
            // The profile is now fully loaded against the laid-out editor view.
            // Save the loaded element list immediately so the first edit is durable.
            if (profile.isElementsLoaded()) profile.save();
            controlsView.saveProfileNow();
            controlsView.invalidate();
            refreshSelection();
        });
        save.setOnClickListener(v -> {
            controlsView.saveProfileNow();
            if (profile != null && profile.isElementsLoaded()) profile.save();
            Toast.makeText(this, "Distribución guardada", Toast.LENGTH_SHORT).show();
            finish();
        });
        refreshSelection();
    }

    private interface ScaleChangedListener { void onScaleChanged(float scale); void onScaleFinished(); }

    /** Compact rotary size control: turn left to shrink and right to enlarge. */
    private final class SizeWheel extends View {
        private final Paint dialPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float currentScale = 1.0f;
        private float lastAngle;
        private boolean tracking;
        private ScaleChangedListener listener;

        SizeWheel(android.content.Context context) {
            super(context);
            setContentDescription("Rueda de tamaño: gira a la izquierda para reducir y a la derecha para ampliar");
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        void setOnScaleChanged(ScaleChangedListener listener) { this.listener = listener; }
        void setScaleValue(float scale) { currentScale = Math.max(0.55f, Math.min(3.0f, scale)); invalidate(); }

        private float angle(float x, float y) {
            return (float)Math.toDegrees(Math.atan2(y - getHeight() / 2f, x - getWidth() / 2f));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - dp(3);
            dialPaint.setStyle(Paint.Style.FILL);
            dialPaint.setColor(0xFF321417);
            canvas.drawCircle(cx, cy, radius, dialPaint);
            dialPaint.setStyle(Paint.Style.STROKE);
            dialPaint.setStrokeWidth(dp(2));
            dialPaint.setColor(0xFFB78A4B);
            canvas.drawCircle(cx, cy, radius, dialPaint);
            float progress = (currentScale - 0.55f) / (3.0f - 0.55f);
            for (int i = 0; i <= 10; i++) {
                float a = (float)Math.toRadians(-135 + i * 27);
                float inner = radius * 0.56f, outer = radius * 0.82f;
                dialPaint.setStrokeWidth(dp(i % 5 == 0 ? 2 : 1));
                dialPaint.setColor(i / 10f <= progress ? 0xFFFFD28A : 0xFF777777);
                canvas.drawLine(cx + (float)Math.cos(a) * inner, cy + (float)Math.sin(a) * inner,
                        cx + (float)Math.cos(a) * outer, cy + (float)Math.sin(a) * outer, dialPaint);
            }
            float needle = (float)Math.toRadians(-135 + progress * 270f);
            dialPaint.setStrokeWidth(dp(2));
            dialPaint.setColor(Color.WHITE);
            canvas.drawLine(cx, cy, cx + (float)Math.cos(needle) * radius * 0.52f,
                    cy + (float)Math.sin(needle) * radius * 0.52f, dialPaint);
            dialPaint.setStyle(Paint.Style.FILL);
            dialPaint.setColor(0xFFE9C28B);
            canvas.drawCircle(cx, cy, dp(2), dialPaint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX(), y = event.getY();
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                tracking = true;
                lastAngle = angle(x, y);
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            if (event.getAction() == MotionEvent.ACTION_MOVE && tracking) {
                float next = angle(x, y);
                float delta = next - lastAngle;
                while (delta > 180f) delta -= 360f;
                while (delta < -180f) delta += 360f;
                // A full turn changes the control size smoothly without a tiny touch target.
                currentScale = Math.max(0.55f, Math.min(3.0f, currentScale + delta / 180f * 0.65f));
                lastAngle = next;
                if (listener != null) listener.onScaleChanged(currentScale);
                invalidate();
                return true;
            }
            if ((event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) && tracking) {
                tracking = false;
                if (listener != null) listener.onScaleFinished();
                performClick();
                return true;
            }
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    private Button makeButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(Color.WHITE);
        button.setTextSize(13);
        button.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF65191D);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), 0xFFB78A4B);
        button.setBackground(bg);
        button.setPadding(dp(4), 0, dp(4), 0);
        return button;
    }

    @Override protected void onPause() {
        if (controlsView != null) controlsView.saveProfileNow();
        if (profile != null && profile.isElementsLoaded()) profile.save();
        super.onPause();
    }

    private void resizeSelected(float factor) {
        if (controlsView == null) return;
        com.winlator.cmod.inputcontrols.ControlElement element = controlsView.getSelectedElement();
        if (element == null) {
            Toast.makeText(this, "Primero toca el control que quieres cambiar.", Toast.LENGTH_SHORT).show();
            return;
        }
        float scale = Math.max(0.55f, Math.min(3.0f, element.getScale() * factor));
        element.setScale(scale);
        controlsView.saveProfileNow();
        if (profile != null && profile.isElementsLoaded()) profile.save();
        controlsView.invalidate();
        refreshSelection();
    }

    private void refreshSelection() {
        if (selectedLabel == null || controlsView == null) return;
        com.winlator.cmod.inputcontrols.ControlElement element = controlsView.getSelectedElement();
        selectedLabel.setText(element == null
                ? "Selecciona y arrastra · rueda ← / →"
                : controlName(element) + " · " + Math.round(element.getScale() * 100) + "%");
        float scale = element != null ? element.getScale() : 1.0f;
        if (sizeValue != null) sizeValue.setText(Math.round(scale * 100f) + "%");
        if (sizeWheel != null) {
            sizeWheel.setScaleValue(scale);
            sizeWheel.setEnabled(element != null);
            sizeWheel.setAlpha(element != null ? 1.0f : 0.45f);
        }
        if (sizeSlider != null) {
            syncingSizeSlider = true;
            sizeSlider.setProgress(Math.max(0, Math.min(245, Math.round((scale - 0.55f) * 100f))));
            sizeSlider.setEnabled(element != null);
            sizeSlider.setAlpha(element != null ? 1.0f : 0.45f);
            syncingSizeSlider = false;
        }
    }

    private String controlName(com.winlator.cmod.inputcontrols.ControlElement element) {
        if (element == null || element.getBindingCount() == 0) return "Control";
        String binding = element.getBindingAt(0).name();
        switch (binding) {
            case "GAMEPAD_BUTTON_A": return "Interactuar / recoger";
            case "GAMEPAD_BUTTON_B": return "Linterna";
            case "GAMEPAD_BUTTON_X": return "Recargar";
            case "GAMEPAD_BUTTON_Y": return "Curar / comunicador";
            case "GAMEPAD_BUTTON_L1": return "Arsenal";
            case "GAMEPAD_BUTTON_L2": return "Apuntar";
            case "GAMEPAD_BUTTON_R1": return "Cubrirse";
            case "GAMEPAD_BUTTON_R2": return "Golpe cuerpo a cuerpo";
            case "GAMEPAD_BUTTON_L3": return "Esprintar";
            case "GAMEPAD_BUTTON_R3": return "Sigilo";
            case "GAMEPAD_BUTTON_START": return "Pausa";
            case "GAMEPAD_BUTTON_SELECT": return "Mapa";
            case "GAMEPAD_LEFT_THUMB_UP": return "Movimiento";
            case "GAMEPAD_RIGHT_THUMB_UP": return "Cámara";
            default: return binding.replace("GAMEPAD_BUTTON_", "").replace('_', ' ');
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
