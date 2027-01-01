package com.winlator.cmod;

import android.graphics.Color;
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
        selectedLabel.setText("MOVER: arrastra · TAMAÑO: − / +");
        selectedLabel.setTextColor(Color.WHITE);
        selectedLabel.setTextSize(9);
        selectedLabel.setSingleLine(true);
        selectedLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        selectedLabel.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        selectedLabel.setPadding(dp(5), 0, dp(5), 0);
        bar.addView(selectedLabel, new LinearLayout.LayoutParams(0, -1, 1f));

        Button smaller = makeButton("−");
        Button larger = makeButton("+");
        Button save = makeButton("GUARDAR");
        bar.addView(smaller, new LinearLayout.LayoutParams(dp(25), dp(25)));
        LinearLayout.LayoutParams largerLp = new LinearLayout.LayoutParams(dp(25), dp(25));
        largerLp.leftMargin = dp(6);
        bar.addView(larger, largerLp);
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(dp(54), dp(25));
        saveLp.leftMargin = dp(8);
        bar.addView(save, saveLp);

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(dp(204), dp(36), Gravity.BOTTOM | Gravity.LEFT);
        barLp.leftMargin = dp(10);
        barLp.bottomMargin = dp(10);
        root.addView(bar, barLp);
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
            profile.loadElements(controlsView);
            // Keep the four face buttons circular in the TEW2 touch layout.
            for (com.winlator.cmod.inputcontrols.ControlElement element : profile.getElements()) {
                com.winlator.cmod.inputcontrols.Binding binding = element.getBindingAt(0);
                if (binding == com.winlator.cmod.inputcontrols.Binding.GAMEPAD_BUTTON_A ||
                    binding == com.winlator.cmod.inputcontrols.Binding.GAMEPAD_BUTTON_B ||
                    binding == com.winlator.cmod.inputcontrols.Binding.GAMEPAD_BUTTON_X ||
                    binding == com.winlator.cmod.inputcontrols.Binding.GAMEPAD_BUTTON_Y) {
                    element.setShape(com.winlator.cmod.inputcontrols.ControlElement.Shape.CIRCLE);
                }
            }
            controlsView.setProfile(profile);
            controlsView.setShowTouchscreenControls(true);
            // Persist only after the profile has been loaded into the real editor view.
            controlsView.saveProfileNow();
            controlsView.invalidate();
            refreshSelection();
        });
        smaller.setOnClickListener(v -> resizeSelected(0.9f));
        larger.setOnClickListener(v -> resizeSelected(1.1f));
        save.setOnClickListener(v -> {
            controlsView.saveProfileNow();
            Toast.makeText(this, "Distribución guardada", Toast.LENGTH_SHORT).show();
            finish();
        });
        refreshSelection();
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

    private void resizeSelected(float factor) {
        if (controlsView == null) return;
        com.winlator.cmod.inputcontrols.ControlElement element = controlsView.getSelectedElement();
        if (element == null) {
            Toast.makeText(this, "Primero toca el control que quieres cambiar.", Toast.LENGTH_SHORT).show();
            return;
        }
        float scale = Math.max(0.55f, Math.min(2.0f, element.getScale() * factor));
        element.setScale(scale);
        controlsView.saveProfileNow();
        controlsView.invalidate();
        refreshSelection();
    }

    private void refreshSelection() {
        if (selectedLabel == null || controlsView == null) return;
        com.winlator.cmod.inputcontrols.ControlElement element = controlsView.getSelectedElement();
        selectedLabel.setText(element == null
                ? "Selecciona y arrastra · tamaño − / +"
                : controlName(element) + " · " + Math.round(element.getScale() * 100) + "%");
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
