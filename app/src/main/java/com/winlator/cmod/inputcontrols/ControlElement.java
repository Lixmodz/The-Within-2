package com.winlator.cmod.inputcontrols;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.view.MotionEvent;

import androidx.core.graphics.ColorUtils;

import com.winlator.cmod.core.CubicBezierInterpolator;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

public class ControlElement {
    public static final float STICK_DEAD_ZONE = 0.15f;
    public static final float DPAD_DEAD_ZONE = 0.3f;
    public static final float STICK_SENSITIVITY = 2.0f;
    public static final float STICK_CROSS_ZONE = 0.3f;
    public static final float TRACKPAD_MIN_SPEED = 0.8f;
    public static final float TRACKPAD_MAX_SPEED = 20.0f;
    public static final byte TRACKPAD_ACCELERATION_THRESHOLD = 4;
    public static final short BUTTON_MIN_TIME_TO_KEEP_PRESSED = 300;
    public enum Type {
        BUTTON, D_PAD, RANGE_BUTTON, STICK, TRACKPAD, DYNAMIC_STICK;

        public static String[] names() {
            Type[] types = values();
            String[] names = new String[types.length];
            for (int i = 0; i < types.length; i++) names[i] = types[i].name().replace("_", "-");
            return names;
        }
    }
    public enum Shape {
        CIRCLE, RECT, ROUND_RECT, SQUARE;

        public static String[] names() {
            Shape[] shapes = values();
            String[] names = new String[shapes.length];
            for (int i = 0; i < shapes.length; i++) names[i] = shapes[i].name().replace("_", " ");
            return names;
        }
    }
    public enum Range {
        FROM_A_TO_Z(26), FROM_0_TO_9(10), FROM_F1_TO_F12(12), FROM_NP0_TO_NP9(10);
        public final byte max;

        Range(int max) {
            this.max = (byte)max;
        }

        public static String[] names() {
            Range[] ranges = values();
            String[] names = new String[ranges.length];
            for (int i = 0; i < ranges.length; i++) names[i] = ranges[i].name().replace("_", " ");
            return names;
        }
    }
    private final InputControlsView inputControlsView;
    private Type type = Type.BUTTON;
    private Shape shape = Shape.CIRCLE;
    private Binding[] bindings = {Binding.NONE, Binding.NONE, Binding.NONE, Binding.NONE};
    private float scale = 1.0f;
    private float deadZone = STICK_DEAD_ZONE;
    private float areaWidthRatio = 0.38f;
    private float areaHeightRatio = 0.64f;
    private float stickRadiusRatio = 0.14f;
    private float dynamicThumbX;
    private float dynamicThumbY;
    private short x;
    private short y;
    private boolean selected = false;
    private boolean toggleSwitch = false;
    private boolean swipeable = false;
    private float opacity = 1.0f;
    private int customColor = 0; 
    private ColorFilter customColorFilter = null;
    private ColorFilter themeColorFilter = null;
    private int themeColorFilterColor = 1; 
    private boolean mouseMoveMode = false;
    private String customIconPath = null;
    private Bitmap customIconBitmap = null;
    private boolean customIconLoadFailed = false;
    private String customThumbPath = null;
    private Bitmap customThumbBitmap = null;
    private boolean customThumbLoadFailed = false;
    private int currentPointerId = -1;
    private final Rect boundingBox = new Rect();
    private final Rect dirtyRect = new Rect();
    private final Rect iconSrcRect = new Rect();
    private final Rect iconDstRect = new Rect();
    private boolean[] states = new boolean[4];
    private boolean boundingBoxNeedsUpdate = true;
    private String text = "";
    private String cachedDisplayText = null;
    private byte iconId;
    private Range range;
    private byte orientation;
    private PointF currentPosition;
    private RangeScroller scroller;
    private CubicBezierInterpolator interpolator;
    private Object touchTime;

    public ControlElement(InputControlsView inputControlsView) {
        this.inputControlsView = inputControlsView;
    }

    private void reset() {
        setBinding(Binding.NONE);
        scroller = null;

        if (type == Type.STICK || type == Type.DYNAMIC_STICK) {
            if (bindings.length < 4) setBindingCount(4);
            bindings[0] = Binding.KEY_W;
            bindings[1] = Binding.KEY_D;
            bindings[2] = Binding.KEY_S;
            bindings[3] = Binding.KEY_A;
        }
        else if(type == Type.D_PAD){
            bindings[0] = Binding.GAMEPAD_DPAD_UP;
            bindings[1] = Binding.GAMEPAD_DPAD_RIGHT;
            bindings[2] = Binding.GAMEPAD_DPAD_DOWN;
            bindings[3] = Binding.GAMEPAD_DPAD_LEFT;
        }
        else if (type == Type.TRACKPAD) {
            bindings[0] = Binding.GAMEPAD_RIGHT_THUMB_UP;
            bindings[1] = Binding.GAMEPAD_RIGHT_THUMB_RIGHT;
            bindings[2] = Binding.GAMEPAD_RIGHT_THUMB_DOWN;
            bindings[3] = Binding.GAMEPAD_RIGHT_THUMB_LEFT;
        }
        else if (type == Type.RANGE_BUTTON) {
            scroller = new RangeScroller(inputControlsView, this);
        }

        text = "";
        cachedDisplayText = null;
        iconId = 0;
        range = null;
        boundingBoxNeedsUpdate = true;
    }

    public Type getType() {
        return type;
    }

    public void setType(Type type) {
        this.type = type;
        reset();
    }

    public int getBindingCount() {
        return bindings.length;
    }

    public int getFirstBindingIndex() {
        for (int i = 0; i < bindings.length; i++) if (bindings[i] != Binding.NONE) return i;
        return 0;
    }

    public int getLastBindingIndex() {
        int last = 0;
        for (int i = 0; i < bindings.length; i++) if (bindings[i] != Binding.NONE) last = i;
        return last;
    }

    public void setBindingCount(int bindingCount) {
        bindings = new Binding[bindingCount];
        setBinding(Binding.NONE);
        states = new boolean[bindingCount];
        boundingBoxNeedsUpdate = true;
    }

    public Shape getShape() {
        return shape;
    }

    public void setShape(Shape shape) {
        this.shape = shape;
        boundingBoxNeedsUpdate = true;
    }

    public Range getRange() {
        return range != null ? range : Range.FROM_A_TO_Z;
    }

    public void setRange(Range range) {
        this.range = range;
    }

    public byte getOrientation() {
        return orientation;
    }

    public void setOrientation(byte orientation) {
        this.orientation = orientation;
        boundingBoxNeedsUpdate = true;
    }

    public boolean isToggleSwitch() {
        return toggleSwitch;
    }

    public void setToggleSwitch(boolean toggleSwitch) {
        this.toggleSwitch = toggleSwitch;
    }

    public boolean isMouseMoveMode() {
        return mouseMoveMode;
    }

    public void setMouseMoveMode(boolean mouseMoveMode) {
        this.mouseMoveMode = mouseMoveMode;
    }

    public String getCustomIconPath() {
        return customIconPath;
    }

    public void setCustomIconPath(String path) {
        if (customIconBitmap != null) {
            customIconBitmap.recycle();
            customIconBitmap = null;
        }
        this.customIconLoadFailed = false;
        this.customIconPath = (path != null && !path.isEmpty()) ? path : null;
    }

    public String getCustomThumbPath() {
        return customThumbPath;
    }

    public void setCustomThumbPath(String path) {
        if (customThumbBitmap != null) {
            customThumbBitmap.recycle();
            customThumbBitmap = null;
        }
        this.customThumbLoadFailed = false;
        this.customThumbPath = (path != null && !path.isEmpty()) ? path : null;
    }

    public Binding getBindingAt(int index) {
        return index < bindings.length ? bindings[index] : Binding.NONE;
    }

    public void setBindingAt(int index, Binding binding) {
        if (index >= bindings.length) {
            int oldLength = bindings.length;
            bindings = Arrays.copyOf(bindings, index+1);
            Arrays.fill(bindings, oldLength, bindings.length, Binding.NONE);
            states = new boolean[bindings.length];
            boundingBoxNeedsUpdate = true;
        }
        bindings[index] = binding;
        cachedDisplayText = null;
    }

    public void setBinding(Binding binding) {
        Arrays.fill(bindings, binding);
        cachedDisplayText = null;
    }

    public float getScale() {
        return scale;
    }

    public void setScale(float scale) {
        this.scale = scale;
        boundingBoxNeedsUpdate = true;
    }

    /** Set a control's on-screen width in pixels while preserving its supplied PNG aspect ratio. */
    public void setTargetWidthPx(int targetWidth) {
        if (targetWidth <= 0 || inputControlsView == null) return;
        float snapping = Math.max(1, inputControlsView.getSnappingSize());
        float baseWidth;
        if (type == Type.STICK || type == Type.TRACKPAD) {
            baseWidth = snapping * 12f;
        } else if (type == Type.BUTTON) {
            float aspect = 1f;
            Bitmap skin = getVisibleControlSkin();
            if (skin != null && skin.getHeight() > 0) {
                aspect = skin.getWidth() / (float) skin.getHeight();
            }
            baseWidth = snapping * 5.12f * aspect;
        } else {
            return;
        }
        if (baseWidth > 0f) setScale(targetWidth / baseWidth);
    }

    public float getDeadZone() {
        return deadZone;
    }

    public void setDeadZone(float deadZone) {
        if (Float.isNaN(deadZone) || Float.isInfinite(deadZone)) return;
        this.deadZone = Math.max(0f, Math.min(0.5f, deadZone));
    }

    public float getAreaWidthRatio() { return areaWidthRatio; }
    public void setAreaWidthRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        areaWidthRatio = Math.max(0.15f, Math.min(1f, value));
        boundingBoxNeedsUpdate = true;
    }

    public float getAreaHeightRatio() { return areaHeightRatio; }
    public void setAreaHeightRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        areaHeightRatio = Math.max(0.15f, Math.min(1f, value));
        boundingBoxNeedsUpdate = true;
    }

    public float getStickRadiusRatio() { return stickRadiusRatio; }
    public void setStickRadiusRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        stickRadiusRatio = Math.max(0.05f, Math.min(0.3f, value));
    }

    public boolean isDynamicStickActive() {
        return type == Type.DYNAMIC_STICK && currentPointerId != -1;
    }

    public int getDynamicStickRadiusPixels() {
        return Math.max(1, (int)(Math.min(inputControlsView.getMaxWidth(),
                inputControlsView.getMaxHeight()) * stickRadiusRatio * scale));
    }

    public float getOpacity() {
        return opacity;
    }

    public void setOpacity(float opacity) {
        this.opacity = Math.max(0f, Math.min(1f, opacity));
    }

    public short getX() {
        return x;
    }

    public void setX(int x) {
        this.x = (short)x;
        boundingBoxNeedsUpdate = true;
    }

    public short getY() {
        return y;
    }

    public void setY(int y) {
        this.y = (short)y;
        boundingBoxNeedsUpdate = true;
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text != null ? text : "";
        cachedDisplayText = null;
    }

    public byte getIconId() {
        return iconId;
    }

    public void setIconId(int iconId) {
        this.iconId = (byte)iconId;
    }

    public int getCustomColor() {
        return customColor;
    }

    public void setCustomColor(int customColor) {
        this.customColor = customColor;
        this.customColorFilter = customColor != 0 ? new PorterDuffColorFilter(customColor, PorterDuff.Mode.SRC_IN) : null;
    }

    public boolean hasCustomColor() {
        return customColor != 0;
    }

    public Rect getBoundingBox() {
        if (boundingBoxNeedsUpdate) computeBoundingBox();
        return boundingBox;
    }

    private Rect computeBoundingBox() {
        int snappingSize = inputControlsView.getSnappingSize();
        int halfWidth = 0;
        int halfHeight = 0;

        switch (type) {
            case BUTTON:
                switch (shape) {
                    case RECT:
                    case ROUND_RECT:
                        halfWidth = snappingSize * 4;
                        halfHeight = snappingSize * 2;
                        break;
                    case SQUARE:
                        halfWidth = (int)(snappingSize * 2.5f);
                        halfHeight = (int)(snappingSize * 2.5f);
                        break;
                    case CIRCLE:
                        halfWidth = snappingSize * 3;
                        halfHeight = snappingSize * 3;
                        break;
                }
                break;
            case D_PAD: {
                halfWidth = snappingSize * 8;
                halfHeight = snappingSize * 8;
                break;
            }
            case DYNAMIC_STICK: {
                halfWidth = (int)(inputControlsView.getMaxWidth() * areaWidthRatio * 0.5f);
                halfHeight = (int)(inputControlsView.getMaxHeight() * areaHeightRatio * 0.5f);
                break;
            }
            case TRACKPAD:
            case STICK: {
                halfWidth = snappingSize * 6;
                halfHeight = snappingSize * 6;
                break;
            }
            case RANGE_BUTTON: {
                halfWidth = snappingSize * ((bindings.length * 4) / 2);
                halfHeight = snappingSize * 2;

                if (orientation == 1) {
                    int tmp = halfWidth;
                    halfWidth = halfHeight;
                    halfHeight = tmp;
                }
                break;
            }
        }

        if (type != Type.DYNAMIC_STICK) {
            halfWidth *= scale;
            halfHeight *= scale;
        }
        // Use each supplied PNG's native aspect ratio for the visible and touch bounds.
        if (type == Type.BUTTON) {
            Bitmap skin = getVisibleControlSkin();
            if (skin != null && skin.getHeight() > 0) {
                // Give the complete supplied PNG a more comfortable on-screen size.
                // The hitbox is derived from these same bounds, so transparent margins
                // and visible artwork stay aligned and do not create accidental taps.
                halfHeight = Math.round(halfHeight * 1.28f);
                halfWidth = Math.max(1, Math.round(halfHeight * skin.getWidth() / (float)skin.getHeight()));
            }
        }
        boundingBox.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight);
        boundingBoxNeedsUpdate = false;
        return boundingBox;
    }

    private String getBindingTextAt(int index) {
        Binding binding = getBindingAt(index);
        String text = binding.toString().replace("NUMPAD ", "NP").replace("BUTTON ", "");
        if (text.length() > 7) {
            String[] parts = text.split(" ");
            StringBuilder sb = new StringBuilder();
            for (String part : parts) sb.append(part.charAt(0));
            return (binding.isMouse() ? "M" : "")+ sb;
        }
        else return text;
    }

    private String getDisplayText() {
        if (cachedDisplayText != null) return cachedDisplayText;
        String computed;
        if (text != null && !text.isEmpty()) {
            computed = text;
        }
        else if (type == Type.BUTTON) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < bindings.length; i++) {
                if (bindings[i] != Binding.NONE) {
                    if (sb.length() > 0) sb.append("+");
                    sb.append(getBindingTextAt(i));
                }
            }
            computed = sb.length() > 0 ? sb.toString() : getBindingTextAt(0);
        }
        else computed = getBindingTextAt(0);
        cachedDisplayText = computed;
        return computed;
    }

    private static float getTextSizeForWidth(Paint paint, String text, float desiredWidth) {
        final byte testTextSize = 48;
        paint.setTextSize(testTextSize);
        return testTextSize * desiredWidth / paint.measureText(text);
    }

    private static String getRangeTextForIndex(Range range, int index) {
        String text = "";
        switch (range) {
            case FROM_A_TO_Z:
                text = String.valueOf((char)(65 + index));
                break;
            case FROM_0_TO_9:
                text = String.valueOf((index + 1) % 10);
                break;
            case FROM_F1_TO_F12:
                text = "F"+(index + 1);
                break;
            case FROM_NP0_TO_NP9:
                text = "NP"+((index + 1) % 10);
                break;
        }
        return text;
    }

    private static Binding getRangeBindingForIndex(Range range, int index) {
        switch (range) {
            case FROM_A_TO_Z:
                return Binding.valueOf("KEY_"+((char)(65 + index)));
            case FROM_0_TO_9:
                return Binding.valueOf("KEY_"+((index + 1) % 10));
            case FROM_F1_TO_F12:
                return Binding.valueOf("KEY_F"+(index + 1));
            case FROM_NP0_TO_NP9:
                return Binding.valueOf("KEY_KP_"+((index + 1) % 10));
            default:
                return Binding.NONE;
        }
    }

    private static int rgba(int a, int r, int g, int b) {
        return ((a & 0xff) << 24) | ((r & 0xff) << 16) | ((g & 0xff) << 8) | (b & 0xff);
    }

    
    
    
    private float getEffectiveOpacity() {
        float combined = opacity * inputControlsView.getOverlayOpacity();
        return inputControlsView.isEditMode() ? Math.max(0.35f, combined) : combined;
    }

    
    
    
    private int withAlpha(int color, int alpha) {
        int scaledAlpha = (int)(alpha * getEffectiveOpacity());
        if (scaledAlpha < 0) scaledAlpha = 0;
        if (scaledAlpha > 255) scaledAlpha = 255;
        return (color & 0x00ffffff) | ((scaledAlpha & 0xff) << 24);
    }

    // Keep only the live stick feedback legible with a translucent overlay.
    // The existing draw calls and dirty regions remain unchanged.
    private int withStickFeedbackAlpha(int color, int alpha) {
        float effectiveOpacity = getEffectiveOpacity();
        if (opacity > 0f && inputControlsView.getOverlayOpacity() > 0f)
            effectiveOpacity = Math.max(effectiveOpacity, 0.7f);
        int scaledAlpha = Math.min(255, (int)(alpha * effectiveOpacity));
        return (color & 0x00ffffff) | (scaledAlpha << 24);
    }

    private static final int WINLATOR_BLUE = 0xff2184ff;
    private static final int DARK_SURFACE = 0xff06111d;
    private static final int EDGE_SOFT = 0xff7fa8d8;

    
    
    private int getThemeColor() {
        if (customColor != 0) return customColor;
        ControlsProfile profile = inputControlsView.getProfile();
        // Neutral cool-grey accent matches GameHub's translucent glass controls.
        return 0xffb9c8d8;
    }

    private boolean isVisuallyPressed() {
        return selected || currentPointerId != -1;
    }

    private void invalidateSelf() {
        Rect rect = getBoundingBox();
        int pad = Math.max(4, inputControlsView.getSnappingSize() * 2);
        if (type == Type.STICK) pad = Math.max(pad, rect.width() / 4);
        if (type == Type.DYNAMIC_STICK) pad = Math.max(pad, getDynamicStickRadiusPixels() * 2);
        dirtyRect.set(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad);
        inputControlsView.invalidateElement(dirtyRect);
    }

    private void invalidateDynamicThumb(float oldX, float oldY, float newX, float newY) {
        int pad = (int)(getDynamicStickRadiusPixels() * 0.5f) + 4;
        inputControlsView.invalidate((int)Math.floor(Math.min(oldX, newX)) - pad,
                (int)Math.floor(Math.min(oldY, newY)) - pad,
                (int)Math.ceil(Math.max(oldX, newX)) + pad,
                (int)Math.ceil(Math.max(oldY, newY)) + pad);
    }

    private void setupPaint(Paint paint, Paint.Style style, int color, float strokeWidth) {
        paint.setStyle(style);
        paint.setColor(color);
        paint.setStrokeWidth(strokeWidth);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColorFilter(null);
        paint.setAntiAlias(true);
    }

    private void drawCenteredText(Canvas canvas, String text, float cx, float cy, float maxWidth, float maxSize, int color) {
        Paint paint = inputControlsView.getPaint();
        int alpha = (color >>> 24) & 0xff;
        setupPaint(paint, Paint.Style.FILL, withAlpha(color, alpha), 0);
        paint.setTextSize(Math.min(getTextSizeForWidth(paint, text, maxWidth), maxSize));
        canvas.drawText(text, cx, cy - ((paint.descent() + paint.ascent()) * 0.5f), paint);
    }

    private int colorForText(String text) {
        return getThemeColor();
    }

    private void drawSoftRoundRect(Canvas canvas, float left, float top, float right, float bottom, float radius, boolean active) {
        Paint paint = inputControlsView.getPaint();

        
        setupPaint(paint, Paint.Style.STROKE, withAlpha(getThemeColor(), active ? 64 : 16), Math.max(1f, inputControlsView.getSnappingSize() * 0.55f * scale));
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);

        setupPaint(paint, Paint.Style.STROKE, withAlpha(EDGE_SOFT, active ? 70 : 28), Math.max(1f, inputControlsView.getSnappingSize() * 0.22f * scale));
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);

        setupPaint(paint, Paint.Style.FILL, active ? withAlpha(getThemeColor(), 190) : withAlpha(DARK_SURFACE, 135), 0);
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);

        
        float inset = Math.max(1f, inputControlsView.getSnappingSize() * 0.35f * scale);
        setupPaint(paint, Paint.Style.STROKE, withAlpha(0xffffffff, active ? 58 : 24), Math.max(1f, inputControlsView.getSnappingSize() * 0.08f * scale));
        canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset, Math.max(0, radius - inset), Math.max(0, radius - inset), paint);
    }

    private void drawSoftCircle(Canvas canvas, float cx, float cy, float radius, boolean active, int accentColor, boolean fillActive) {
        Paint paint = inputControlsView.getPaint();

        setupPaint(paint, Paint.Style.STROKE, withAlpha(getThemeColor(), active ? 72 : 18), Math.max(1f, inputControlsView.getSnappingSize() * 0.55f * scale));
        canvas.drawCircle(cx, cy, radius, paint);

        setupPaint(paint, Paint.Style.STROKE, withAlpha(EDGE_SOFT, active ? 74 : 30), Math.max(1f, inputControlsView.getSnappingSize() * 0.20f * scale));
        canvas.drawCircle(cx, cy, radius, paint);

        setupPaint(paint, Paint.Style.FILL, active && fillActive ? withAlpha(0xff8795a3, 105) : withAlpha(DARK_SURFACE, 92), 0);
        canvas.drawCircle(cx, cy, radius, paint);

        setupPaint(paint, Paint.Style.STROKE, withAlpha(0xffffffff, active ? 44 : 18), Math.max(1f, inputControlsView.getSnappingSize() * 0.08f * scale));
        canvas.drawCircle(cx, cy, radius * 0.88f, paint);
    }

    // Circular GameHub-style glass button shared by A/B/X/Y. Icons are drawn above it.
    private void drawGameHubFaceButton(Canvas canvas, float cx, float cy, float radius,
            boolean active, int snappingSize) {
        Paint paint = inputControlsView.getPaint();
        float opacity = getEffectiveOpacity();
        float outer = radius * 0.98f;

        // A/B/X/Y keep their crimson glass finish; the other controls stay neutral GameHub grey.
        setupPaint(paint, Paint.Style.FILL,
                withAlpha(active ? 0xff9f142b : 0xff351018, (int)((active ? 175 : 118) * opacity)), 0);
        canvas.drawCircle(cx, cy, outer, paint);

        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffe45a70, (int)((active ? 220 : 155) * opacity)),
                Math.max(1.2f, snappingSize * 0.15f * scale));
        canvas.drawCircle(cx, cy, outer * 0.98f, paint);

        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffffa0ad, (int)((active ? 105 : 58) * opacity)),
                Math.max(1f, snappingSize * 0.07f * scale));
        canvas.drawCircle(cx, cy, outer * 0.88f, paint);

        setupPaint(paint, Paint.Style.FILL,
                withAlpha(0xffff657b, (int)((active ? 48 : 25) * opacity)), 0);
        canvas.drawCircle(cx - outer * 0.22f, cy - outer * 0.30f, outer * 0.52f, paint);
    }

    private void drawTriangle(Canvas canvas, float cx, float cy, float size, int direction, int color) {
        Paint paint = inputControlsView.getPaint();
        Path path = inputControlsView.getPath();
        path.reset();

        if (direction == 0) { 
            path.moveTo(cx, cy - size);
            path.lineTo(cx - size * 0.85f, cy + size * 0.65f);
            path.lineTo(cx + size * 0.85f, cy + size * 0.65f);
        }
        else if (direction == 1) { 
            path.moveTo(cx + size, cy);
            path.lineTo(cx - size * 0.65f, cy - size * 0.85f);
            path.lineTo(cx - size * 0.65f, cy + size * 0.85f);
        }
        else if (direction == 2) { 
            path.moveTo(cx, cy + size);
            path.lineTo(cx - size * 0.85f, cy - size * 0.65f);
            path.lineTo(cx + size * 0.85f, cy - size * 0.65f);
        }
        else { 
            path.moveTo(cx - size, cy);
            path.lineTo(cx + size * 0.65f, cy - size * 0.85f);
            path.lineTo(cx + size * 0.65f, cy + size * 0.85f);
        }
        path.close();

        setupPaint(paint, Paint.Style.FILL, color, 0);
        canvas.drawPath(path, paint);
    }

    private void drawStarDPad(Canvas canvas, float cx, float cy, float size, boolean[] pressed) {
        float r = size * 0.49f;
        float valley = size * 0.20f;
        Path star = inputControlsView.getPath();
        star.reset();
        star.moveTo(cx, cy - r);
        star.cubicTo(cx + valley * 0.55f, cy - valley * 0.75f, cx + valley * 0.75f, cy - valley * 0.55f, cx + r, cy);
        star.cubicTo(cx + valley * 0.75f, cy + valley * 0.55f, cx + valley * 0.55f, cy + valley * 0.75f, cx, cy + r);
        star.cubicTo(cx - valley * 0.55f, cy + valley * 0.75f, cx - valley * 0.75f, cy + valley * 0.55f, cx - r, cy);
        star.cubicTo(cx - valley * 0.75f, cy - valley * 0.55f, cx - valley * 0.55f, cy - valley * 0.75f, cx, cy - r);
        star.close();

        Paint paint = inputControlsView.getPaint();
        float opacity = getEffectiveOpacity();
        setupPaint(paint, Paint.Style.FILL, withAlpha(0xff5a101d, (int)(155 * opacity)), 0);
        canvas.drawPath(star, paint);
        setupPaint(paint, Paint.Style.STROKE, withAlpha(0xffed526b, (int)(165 * opacity)),
                Math.max(1.2f, size * 0.018f));
        canvas.drawPath(star, paint);

        float arm = size * 0.23f;
        float arrow = size * 0.075f;
        int idle = withAlpha(0xffffa0ad, (int)(190 * opacity));
        int active = withAlpha(0xffffe1e5, (int)(250 * opacity));
        drawTriangle(canvas, cx, cy - arm, arrow, 0, pressed.length > 0 && pressed[0] ? active : idle);
        drawTriangle(canvas, cx + arm, cy, arrow, 1, pressed.length > 1 && pressed[1] ? active : idle);
        drawTriangle(canvas, cx, cy + arm, arrow, 2, pressed.length > 2 && pressed[2] ? active : idle);
        drawTriangle(canvas, cx - arm, cy, arrow, 3, pressed.length > 3 && pressed[3] ? active : idle);
    }

    private void drawDPadPiece(Canvas canvas, float cx, float cy, float size, int direction, boolean active) {
        float radius = size * 0.28f;
        drawSoftRoundRect(canvas, cx - size * 0.5f, cy - size * 0.5f, cx + size * 0.5f, cy + size * 0.5f, radius, active);
        drawTriangle(canvas, cx, cy, size * 0.22f, direction, active ? withAlpha(0xffffffff, 255) : withAlpha(getThemeColor(), 255));
    }

    private void drawMouseGlyph(Canvas canvas, float cx, float cy, float size, int color) {
        Paint paint = inputControlsView.getPaint();
        float w = size * 0.42f;
        float h = size * 0.62f;
        float r = w * 0.5f;
        setupPaint(paint, Paint.Style.STROKE, color, Math.max(1f, size * 0.035f));
        canvas.drawRoundRect(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f, r, r, paint);
        canvas.drawLine(cx, cy - h * 0.48f, cx, cy - h * 0.15f, paint);
    }

    private static final java.util.Map<String, Bitmap> tew2ActionIcons = new java.util.HashMap<>();
    private static final java.util.Map<String, Bitmap> tew2ControlSkins = new java.util.HashMap<>();

    private String getTew2ControlSkinFile() {
        Binding binding = getBindingAt(0);
        if (type == Type.D_PAD) return "dpad.png";
        if (type == Type.STICK || type == Type.DYNAMIC_STICK) return "stick_fondo.png";
        switch (binding) {
            case GAMEPAD_BUTTON_A: return "a.png";
            case GAMEPAD_BUTTON_B: return "b.png";
            case GAMEPAD_BUTTON_X: return "x.png";
            case GAMEPAD_BUTTON_Y: return "y.png";
            case GAMEPAD_BUTTON_L3: return "l3.png";
            case GAMEPAD_BUTTON_R3: return "r3.png";
            case GAMEPAD_BUTTON_L1: return "lb.png";
            case GAMEPAD_BUTTON_L2: return "lt.png";
            case GAMEPAD_BUTTON_R1: return "rb.png";
            case GAMEPAD_BUTTON_R2: return "rt.png";
            case GAMEPAD_BUTTON_START: return "menu.png";
            default: return null;
        }
    }

    private Bitmap loadBundledControlSkin(String file) {
        if (file == null) return null;
        synchronized (tew2ControlSkins) {
            Bitmap bitmap = tew2ControlSkins.get(file);
            if (bitmap != null && !bitmap.isRecycled()) return bitmap;
            try (java.io.InputStream in = inputControlsView.getContext().getAssets()
                    .open("app_image/controls/" + file)) {
                bitmap = android.graphics.BitmapFactory.decodeStream(in);
                if (bitmap != null) tew2ControlSkins.put(file, bitmap);
            } catch (Exception error) {
                android.util.Log.w("TEW2Controls", "Missing control skin " + file, error);
            }
            return bitmap;
        }
    }

    private Bitmap getVisibleControlSkin() {
        Bitmap custom = loadCustomIconBitmap();
        if (custom != null) return custom;
        return loadBundledControlSkin(getTew2ControlSkinFile());
    }

    private boolean hitInsideBitmap(Bitmap bitmap, Rect bounds, float touchX, float touchY) {
        if (bitmap == null || bitmap.isRecycled() || !bounds.contains((int)touchX, (int)touchY)) return false;
        int px = Math.max(0, Math.min(bitmap.getWidth() - 1,
                (int)((touchX - bounds.left) * bitmap.getWidth() / Math.max(1f, bounds.width()))));
        int py = Math.max(0, Math.min(bitmap.getHeight() - 1,
                (int)((touchY - bounds.top) * bitmap.getHeight() / Math.max(1f, bounds.height()))));
        return android.graphics.Color.alpha(bitmap.getPixel(px, py)) > 24;
    }


    private boolean drawTew2Icon(Canvas canvas, float cx, float cy, float width, float height) {
        String file = null;
        switch (getBindingAt(0)) {
            case GAMEPAD_BUTTON_A: file = "agarrar.png"; break;
            case GAMEPAD_BUTTON_B: file = "linterna.png"; break;
            case GAMEPAD_BUTTON_X: file = "recargar.png"; break;
            case GAMEPAD_BUTTON_Y: file = "curar.png"; break;
            case GAMEPAD_BUTTON_L2: file = "apuntar.png"; break;
            case GAMEPAD_BUTTON_R2: file = "disparar.png"; break;
            case GAMEPAD_BUTTON_R1: file = "pegar.png"; break;
            case GAMEPAD_BUTTON_L1: file = "agacharse.png"; break;
            case GAMEPAD_BUTTON_L3: file = "correr.png"; break;
            case GAMEPAD_BUTTON_R3: file = "agacharse.png"; break;
            case GAMEPAD_BUTTON_SELECT: file = "mapa.png"; break;
            default: return false;
        }

        Bitmap icon;
        synchronized (tew2ActionIcons) {
            icon = tew2ActionIcons.get(file);
            if (icon == null || icon.isRecycled()) {
                try (java.io.InputStream in = inputControlsView.getContext().getAssets()
                        .open("app_image/controls/" + file)) {
                    icon = android.graphics.BitmapFactory.decodeStream(in);
                    if (icon != null) tew2ActionIcons.put(file, icon);
                } catch (Exception error) {
                    android.util.Log.w("TEW2Controls", "Unable to load action icon " + file, error);
                    return false;
                }
            }
        }
        if (icon == null) return false;

        // The supplied PNG is the complete control artwork: draw its entire canvas,
        // including its transparent pixels and original silhouette. Do not add a
        // generic circular/rounded button shell behind it.
        Rect dst = new Rect(Math.round(cx - width / 2f), Math.round(cy - height / 2f),
                Math.round(cx + width / 2f), Math.round(cy + height / 2f));
        Paint p = inputControlsView.getPaint();
        p.setAlpha((int)(238 * getEffectiveOpacity()));
        p.setColorFilter(null);
        p.setStyle(Paint.Style.FILL);
        canvas.drawBitmap(icon, null, dst, p);
        p.setAlpha(255);
        return true;
    }
    private String getTew2ShoulderLabel() {
        switch (getBindingAt(0)) {
            case GAMEPAD_BUTTON_L2: return "LT";
            case GAMEPAD_BUTTON_L1: return "LB";
            case GAMEPAD_BUTTON_R2: return "RT";
            case GAMEPAD_BUTTON_R1: return "RB";
            default: return null;
        }
    }

    // Unified TEW2 button shell: same angled GameHub shoulder silhouette for every button.
    // Red translucent glass body; artwork/icons are drawn separately and remain unchanged.
    private void drawTew2RedGlassButton(Canvas canvas, Rect bounds, boolean active, int snappingSize) {
        float inset = Math.max(1.5f, snappingSize * 0.07f);
        float left = bounds.left + inset, top = bounds.top + inset;
        float right = bounds.right - inset, bottom = bounds.bottom - inset;
        float width = right - left, height = bottom - top;
        float shoulder = Math.min(width * 0.19f, height * 0.46f);
        float corner = Math.max(4f, height * 0.22f);
        Path body = inputControlsView.getPath();
        body.reset();
        body.moveTo(left + shoulder, top);
        body.lineTo(right - shoulder, top);
        body.cubicTo(right - shoulder * 0.35f, top, right, top + corner * 0.15f, right, top + corner);
        body.lineTo(right - shoulder * 0.20f, bottom - corner);
        body.cubicTo(right - shoulder * 0.25f, bottom, right - shoulder * 0.42f, bottom, right - shoulder, bottom);
        body.lineTo(left + shoulder, bottom);
        body.cubicTo(left + shoulder * 0.42f, bottom, left + shoulder * 0.25f, bottom, left + shoulder * 0.20f, bottom - corner);
        body.lineTo(left, top + corner);
        body.cubicTo(left, top + corner * 0.15f, left + shoulder * 0.35f, top, left + shoulder, top);
        body.close();
        float opacity = getEffectiveOpacity();
        Paint paint = inputControlsView.getPaint();
        setupPaint(paint, Paint.Style.FILL,
                withAlpha(active ? 0xffa71932 : 0xff5a101d, (int)((active ? 165 : 112) * opacity)), 0);
        canvas.drawPath(body, paint);
        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffed526b, (int)((active ? 190 : 135) * opacity)),
                Math.max(1f, snappingSize * 0.11f * scale));
        canvas.drawPath(body, paint);
        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffffa0ad, (int)((active ? 75 : 42) * opacity)),
                Math.max(1f, snappingSize * 0.055f * scale));
        canvas.drawLine(left + shoulder + corner * 0.35f, top + 1.5f,
                right - shoulder - corner * 0.35f, top + 1.5f, paint);
    }

    // GameHub-inspired shoulder buttons: translucent red body with angled ends.
    private void drawTew2Shoulder(Canvas canvas, Rect bounds, boolean active, String label, int snappingSize) {
        float inset = Math.max(1.5f, snappingSize * 0.07f);
        float left = bounds.left + inset;
        float top = bounds.top + inset;
        float right = bounds.right - inset;
        float bottom = bounds.bottom - inset;
        float width = right - left;
        float height = bottom - top;
        float shoulder = Math.min(width * 0.19f, height * 0.46f);
        float corner = Math.max(4f, height * 0.22f);

        Path body = inputControlsView.getPath();
        body.reset();
        body.moveTo(left + shoulder, top);
        body.lineTo(right - shoulder, top);
        body.cubicTo(right - shoulder * 0.35f, top, right, top + corner * 0.15f, right, top + corner);
        body.lineTo(right - shoulder * 0.20f, bottom - corner);
        body.cubicTo(right - shoulder * 0.25f, bottom, right - shoulder * 0.42f, bottom, right - shoulder, bottom);
        body.lineTo(left + shoulder, bottom);
        body.cubicTo(left + shoulder * 0.42f, bottom, left + shoulder * 0.25f, bottom, left + shoulder * 0.20f, bottom - corner);
        body.lineTo(left, top + corner);
        body.cubicTo(left, top + corner * 0.15f, left + shoulder * 0.35f, top, left + shoulder, top);
        body.close();

        float opacity = getEffectiveOpacity();
        Paint glassPaint = inputControlsView.getPaint();
        setupPaint(glassPaint, Paint.Style.FILL,
                withAlpha(active ? 0xffa71932 : 0xff5a101d, (int)((active ? 165 : 112) * opacity)), 0);
        canvas.drawPath(body, glassPaint);
        setupPaint(glassPaint, Paint.Style.STROKE,
                withAlpha(0xffed526b, (int)((active ? 190 : 135) * opacity)),
                Math.max(1f, snappingSize * 0.11f * scale));
        canvas.drawPath(body, glassPaint);
        setupPaint(glassPaint, Paint.Style.STROKE,
                withAlpha(0xffffa0ad, (int)((active ? 75 : 42) * opacity)),
                Math.max(1f, snappingSize * 0.055f * scale));
        canvas.drawLine(left + shoulder + corner * 0.35f, top + 1.5f,
                right - shoulder - corner * 0.35f, top + 1.5f, glassPaint);

        drawCenteredText(canvas, label, bounds.centerX(), bounds.centerY(),
                bounds.width() * 0.72f, snappingSize * 2.0f * scale, 0xffffffff);
    }

    public void draw(Canvas canvas) {
        int snappingSize = inputControlsView.getSnappingSize();
        Paint paint = inputControlsView.getPaint();
        Rect boundingBox = getBoundingBox();
        float strokeWidth = Math.max(1f, snappingSize * 0.16f * scale);
        boolean active = isVisuallyPressed();

        switch (type) {
            case BUTTON: {
                float cx = boundingBox.centerX();
                float cy = boundingBox.centerY();
                float w = boundingBox.width();
                float h = boundingBox.height();

                String label = getDisplayText();
                // A PNG selected/imported by the user must take priority over the
                // legacy bundled action glyph. Draw the complete bitmap canvas so
                // its original silhouette, artwork and transparent edges are kept.
                Bitmap selectedButtonSkin = getVisibleControlSkin();
                if (selectedButtonSkin != null) {
                    drawSkinBitmap(canvas, selectedButtonSkin,
                            boundingBox.left, boundingBox.top,
                            boundingBox.right, boundingBox.bottom, active ? 255 : 238, active);
                    break;
                }

                int accent = colorForText(label);
                if (iconId > 0) {
                    drawIcon(canvas, cx, cy, w, h, iconId);
                } else {
                    drawCenteredText(canvas, label, cx, cy, w * 0.55f,
                            snappingSize * 2.1f * scale, active ? 0xffffffff : accent);
                }
                break;
            }

            case D_PAD: {
                float cx = boundingBox.centerX();
                float cy = boundingBox.centerY();
                float base = Math.min(boundingBox.width(), boundingBox.height());
                boolean[] pressed = new boolean[] {
                        states.length > 0 && states[0], states.length > 1 && states[1],
                        states.length > 2 && states[2], states.length > 3 && states[3]
                };
                Bitmap dpadSkin = getVisibleControlSkin();
                if (dpadSkin != null) {
                    drawSkinBitmap(canvas, dpadSkin, boundingBox.left, boundingBox.top,
                            boundingBox.right, boundingBox.bottom, active ? 255 : 238, active);
                } else {
                    drawStarDPad(canvas, cx, cy, base * 0.94f, pressed);
                }
                break;
            }

            case RANGE_BUTTON: {
                Range range = getRange();
                float radius = snappingSize * 0.9f * scale;
                float elementSize = scroller.getElementSize();
                float minTextSize = snappingSize * 2 * scale;
                float scrollOffset = scroller.getScrollOffset();
                byte[] rangeIndex = scroller.getRangeIndex();
                Path path = inputControlsView.getPath();
                path.reset();

                drawSoftRoundRect(canvas, boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, active);

                canvas.save();
                path.addRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, radius, Path.Direction.CW);
                canvas.clipPath(path);

                
                
                boolean isPressingSegment = currentPointerId != -1 && !scroller.isScrolling();
                Binding pressedBinding = scroller.getBinding();

                if (orientation == 0) {
                    float startX = boundingBox.left - scrollOffset % elementSize;
                    for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                        int index = i % range.max;
                        String text = getRangeTextForIndex(range, index);
                        boolean segmentPressed = isPressingSegment && pressedBinding == getRangeBindingForIndex(range, index);
                        if (startX < boundingBox.right && startX + elementSize > boundingBox.left) {
                            if (segmentPressed) {
                                setupPaint(paint, Paint.Style.FILL, withAlpha(getThemeColor(), 150), 0);
                                canvas.drawRect(startX, boundingBox.top, startX + elementSize, boundingBox.bottom, paint);
                            }
                            drawCenteredText(canvas, text, startX + elementSize * 0.5f, y, elementSize - strokeWidth * 2, minTextSize, segmentPressed ? 0xffffffff : getThemeColor());
                        }
                        startX += elementSize;
                    }
                }
                else {
                    float startY = boundingBox.top - scrollOffset % elementSize;
                    for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                        String text = getRangeTextForIndex(range, i);
                        boolean segmentPressed = isPressingSegment && pressedBinding == getRangeBindingForIndex(range, i);
                        if (startY < boundingBox.bottom && startY + elementSize > boundingBox.top) {
                            if (segmentPressed) {
                                setupPaint(paint, Paint.Style.FILL, withAlpha(getThemeColor(), 150), 0);
                                canvas.drawRect(boundingBox.left, startY, boundingBox.right, startY + elementSize, paint);
                            }
                            drawCenteredText(canvas, text, x, startY + elementSize * 0.5f, boundingBox.width() - strokeWidth * 2, minTextSize, segmentPressed ? 0xffffffff : getThemeColor());
                        }
                        startY += elementSize;
                    }
                }
                canvas.restore();
                break;
            }

            case DYNAMIC_STICK: {
                if (inputControlsView.isEditMode()) {
                    float corner = snappingSize * 1.5f;
                    setupPaint(paint, Paint.Style.FILL, withAlpha(getThemeColor(), selected ? 48 : 24), 0);
                    canvas.drawRoundRect(boundingBox.left, boundingBox.top,
                            boundingBox.right, boundingBox.bottom, corner, corner, paint);
                    setupPaint(paint, Paint.Style.STROKE, withAlpha(getThemeColor(), selected ? 210 : 100),
                            Math.max(1f, snappingSize * 0.15f));
                    canvas.drawRoundRect(boundingBox.left, boundingBox.top,
                            boundingBox.right, boundingBox.bottom, corner, corner, paint);
                    drawCenteredText(canvas, "Dynamic Stick", boundingBox.centerX(),
                            boundingBox.centerY(), boundingBox.width() * 0.8f,
                            snappingSize * 1.8f, withAlpha(getThemeColor(), 210));
                }
                float radius = getDynamicStickRadiusPixels();
                // Keep the TEW2 movement stick visible at its configured anchor while idle.
                // The dynamic touch area still controls the same analog input; only its
                // idle artwork is rendered so the star is not hidden until first touch.
                if (currentPointerId == -1 || currentPosition == null) {
                    float idleCx = x;
                    float idleCy = y;
                    float idleThumbRadius = radius * 0.42f;
                    Bitmap idleBaseSkin = getVisibleControlSkin();
                    if (idleBaseSkin != null) {
                        drawSkinBitmap(canvas, idleBaseSkin,
                                idleCx - radius, idleCy - radius,
                                idleCx + radius, idleCy + radius, 225);
                    } else {
                        drawTew2StickBase(canvas, idleCx, idleCy, radius,
                                radius * 0.52f, snappingSize, false);
                    }
                    Bitmap idleThumbSkin = loadCustomThumbBitmap();
                    if (idleThumbSkin == null) idleThumbSkin = loadBundledControlSkin("stick_bola.png");
                    if (idleThumbSkin != null) {
                        drawSkinBitmap(canvas, idleThumbSkin,
                                idleCx - idleThumbRadius, idleCy - idleThumbRadius,
                                idleCx + idleThumbRadius, idleCy + idleThumbRadius, 235);
                    } else {
                        drawTew2StickThumb(canvas, idleCx, idleCy, idleThumbRadius,
                                snappingSize, false);
                    }
                    break;
                }
                float cx = currentPosition.x;
                float cy = currentPosition.y;
                float thumbR = radius * 0.42f;
                Bitmap baseSkin = getVisibleControlSkin();
                if (baseSkin != null) {
                    drawSkinBitmap(canvas, baseSkin, cx - radius, cy - radius, cx + radius, cy + radius, 235, active);
                } else {
                    setupPaint(paint, Paint.Style.FILL, withAlpha(DARK_SURFACE, 118), 0);
                    canvas.drawCircle(cx, cy, radius, paint);
                    setupPaint(paint, Paint.Style.STROKE, withStickFeedbackAlpha(getThemeColor(), 225),
                            Math.max(1f, snappingSize * 0.22f * scale));
                    canvas.drawCircle(cx, cy, radius, paint);
                }
                Bitmap thumbSkin = loadCustomThumbBitmap();
                if (thumbSkin == null) thumbSkin = loadBundledControlSkin("stick_bola.png");
                if (thumbSkin != null) {
                    drawSkinBitmap(canvas, thumbSkin, dynamicThumbX - thumbR, dynamicThumbY - thumbR, dynamicThumbX + thumbR, dynamicThumbY + thumbR, 255);
                } else {
                    setupPaint(paint, Paint.Style.FILL, withStickFeedbackAlpha(getThemeColor(), 180), 0);
                    canvas.drawCircle(dynamicThumbX, dynamicThumbY, thumbR, paint);
                    setupPaint(paint, Paint.Style.STROKE, withStickFeedbackAlpha(0xffffffff, 245),
                            Math.max(1f, snappingSize * 0.12f * scale));
                    canvas.drawCircle(dynamicThumbX, dynamicThumbY, thumbR, paint);
                }
                break;
            }

            case STICK: {
                float cx = boundingBox.centerX();
                float cy = boundingBox.centerY();
                float outer = boundingBox.height() * 0.5f;
                float innerRing = outer * 0.52f;
                float thumbRadius = outer * 0.42f;

                Bitmap baseSkin = getVisibleControlSkin();
                if (baseSkin != null) {
                    drawSkinBitmap(canvas, baseSkin, cx - outer, cy - outer, cx + outer, cy + outer, active ? 255 : 225);
                } else {
                    drawTew2StickBase(canvas, cx, cy, outer, innerRing, snappingSize, active);
                }

                float thumbstickX = getCurrentPosition().x;
                float thumbstickY = getCurrentPosition().y;

                Bitmap thumbSkin = loadCustomThumbBitmap();
                if (thumbSkin == null) thumbSkin = loadBundledControlSkin("stick_bola.png");
                if (thumbSkin != null) {
                    drawSkinBitmap(canvas, thumbSkin, thumbstickX - thumbRadius, thumbstickY - thumbRadius, thumbstickX + thumbRadius, thumbstickY + thumbRadius, currentPointerId != -1 ? 255 : 235, currentPointerId != -1);
                } else {
                    drawTew2StickThumb(canvas, thumbstickX, thumbstickY, thumbRadius, snappingSize,
                            currentPointerId != -1);
                }
                break;
            }

            case TRACKPAD: {
                Bitmap trackpadSkin = loadCustomIconBitmap();
                if (trackpadSkin != null) {
                    drawSkinBitmap(canvas, trackpadSkin, boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, active ? 255 : 220);
                } else {
                    float radius = boundingBox.height() * 0.18f;
                    drawSoftRoundRect(canvas, boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, active);
                    drawMouseGlyph(canvas, boundingBox.centerX(), boundingBox.centerY(), Math.min(boundingBox.width(), boundingBox.height()) * 0.45f, withAlpha(getThemeColor(), active ? 220 : 95));
                }
                break;
            }
        }
    }

    // The fixed left movement stick uses a TEW2-inspired dark metal and crimson finish.
    // Input processing and analog response remain unchanged.
    private void drawTew2StickBase(Canvas canvas, float cx, float cy, float outer,
            float innerRing, int snappingSize, boolean active) {
        Paint paint = inputControlsView.getPaint();
        float opacity = getEffectiveOpacity();
        setupPaint(paint, Paint.Style.FILL,
                withAlpha(0xff111216, (int)((active ? 220 : 178) * opacity)), 0);
        canvas.drawCircle(cx, cy, outer, paint);

        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xff7d2026, (int)((active ? 230 : 170) * opacity)),
                Math.max(1.5f, snappingSize * 0.62f * scale));
        canvas.drawCircle(cx, cy, outer * 0.91f, paint);

        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffa83a3d, (int)((active ? 170 : 105) * opacity)),
                Math.max(1f, snappingSize * 0.16f * scale));
        canvas.drawCircle(cx, cy, outer * 0.78f, paint);

        setupPaint(paint, Paint.Style.FILL,
                withAlpha(0xff08090c, (int)(190 * opacity)), 0);
        canvas.drawCircle(cx, cy, innerRing * 0.91f, paint);

        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffc04a43, (int)((active ? 210 : 145) * opacity)),
                Math.max(1f, snappingSize * 0.24f * scale));
        canvas.drawCircle(cx, cy, innerRing, paint);

        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffd6c2a2, (int)(active ? 65 * opacity : 35 * opacity)),
                Math.max(1f, snappingSize * 0.08f * scale));
        canvas.drawCircle(cx, cy, outer * 0.98f, paint);
    }

    // The left movement thumb is a five-point crimson steel star, not a circular knob.
    // Only its artwork changes; stick coordinates and analog input remain untouched.
    private void drawTew2StickThumb(Canvas canvas, float cx, float cy, float radius,
            int snappingSize, boolean pressed) {
        Paint paint = inputControlsView.getPaint();
        float opacity = getEffectiveOpacity();
        float outerRadius = radius * 1.34f;
        float innerRadius = outerRadius * 0.43f;
        Path star = inputControlsView.getPath();
        star.reset();
        for (int i = 0; i < 10; i++) {
            double angle = Math.toRadians(-90.0 + i * 36.0);
            float r = (i & 1) == 0 ? outerRadius : innerRadius;
            float px = cx + (float)Math.cos(angle) * r;
            float py = cy + (float)Math.sin(angle) * r;
            if (i == 0) star.moveTo(px, py); else star.lineTo(px, py);
        }
        star.close();

        setupPaint(paint, Paint.Style.FILL,
                withAlpha(0xff17191d, (int)((pressed ? 255 : 238) * opacity)), 0);
        canvas.drawPath(star, paint);
        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffaeb4bd, (int)((pressed ? 255 : 215) * opacity)),
                Math.max(1.8f, snappingSize * 0.20f * scale));
        canvas.drawPath(star, paint);

        // Reuse the same path at a smaller scale to avoid per-frame Path/Shader allocations.
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(0.88f, 0.88f);
        canvas.translate(-cx, -cy);
        setupPaint(paint, Paint.Style.FILL,
                withAlpha(pressed ? 0xffe12b2b : 0xffa71920,
                        (int)((pressed ? 255 : 235) * opacity)), 0);
        canvas.drawPath(star, paint);
        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xffffb1a0, (int)((pressed ? 210 : 125) * opacity)),
                Math.max(1f, snappingSize * 0.075f * scale));
        canvas.drawPath(star, paint);
        canvas.restore();

        // A few restrained engraved cuts give the star the worn-metal TEW2 finish.
        setupPaint(paint, Paint.Style.STROKE,
                withAlpha(0xff16090b, (int)((pressed ? 155 : 110) * opacity)),
                Math.max(1f, snappingSize * 0.055f * scale));
        canvas.drawLine(cx - outerRadius * 0.38f, cy - outerRadius * 0.12f,
                cx + outerRadius * 0.30f, cy + outerRadius * 0.18f, paint);
        canvas.drawLine(cx - outerRadius * 0.12f, cy + outerRadius * 0.42f,
                cx + outerRadius * 0.18f, cy - outerRadius * 0.32f, paint);
    }

    private Bitmap loadCustomIconBitmap() {
        if (customIconPath == null || customIconLoadFailed) return null;
        if (customIconBitmap == null || customIconBitmap.isRecycled()) {
            try {
                customIconBitmap = android.graphics.BitmapFactory.decodeFile(customIconPath);
            } catch (Exception ignored) {
                customIconBitmap = null;
            }
            if (customIconBitmap == null) customIconLoadFailed = true;
        }
        return customIconBitmap;
    }

    private Bitmap loadCustomThumbBitmap() {
        if (customThumbPath == null || customThumbLoadFailed) return null;
        if (customThumbBitmap == null || customThumbBitmap.isRecycled()) {
            try {
                customThumbBitmap = android.graphics.BitmapFactory.decodeFile(customThumbPath);
            } catch (Exception ignored) {
                customThumbBitmap = null;
            }
            if (customThumbBitmap == null) customThumbLoadFailed = true;
        }
        return customThumbBitmap;
    }

    private void drawSkinBitmap(Canvas canvas, Bitmap bitmap, float left, float top, float right, float bottom, int baseAlpha) {
        drawSkinBitmap(canvas, bitmap, left, top, right, bottom, baseAlpha, false);
    }

    // Red press feedback is clipped by the PNG alpha channel, preserving its silhouette.
    private void drawSkinBitmap(Canvas canvas, Bitmap bitmap, float left, float top,
            float right, float bottom, int baseAlpha, boolean pressed) {
        Paint paint = inputControlsView.getPaint();
        paint.setColor(0xffffffff);
        paint.setColorFilter(pressed
                ? new PorterDuffColorFilter(0xffe32636, PorterDuff.Mode.SRC_ATOP) : null);
        int alpha = (int)(baseAlpha * getEffectiveOpacity());
        paint.setAlpha(Math.max(0, Math.min(255, alpha)));
        iconSrcRect.set(0, 0, bitmap.getWidth(), bitmap.getHeight());
        iconDstRect.set((int)left, (int)top, (int)right, (int)bottom);
        canvas.drawBitmap(bitmap, iconSrcRect, iconDstRect, paint);
        paint.setColorFilter(null);
        paint.setAlpha(255);
    }

    private void drawIcon(Canvas canvas, float cx, float cy, float width, float height, int iconId) {
        Paint paint = inputControlsView.getPaint();

        Bitmap icon = loadCustomIconBitmap();
        boolean isCustom = icon != null;
        if (icon == null) {
            icon = inputControlsView.getIcon((byte)iconId);
        }
        if (icon == null) return;

        paint.setColor(0xffffffff);
        int iconAlpha = (int)(230 * getEffectiveOpacity());
        paint.setAlpha(Math.max(0, Math.min(255, iconAlpha)));

        if (!isCustom) {
            if (customColorFilter != null) {
                paint.setColorFilter(customColorFilter);
            } else {
                int themeColor = getThemeColor();
                if (themeColorFilter == null || themeColorFilterColor != themeColor) {
                    themeColorFilter = new PorterDuffColorFilter(themeColor, PorterDuff.Mode.SRC_IN);
                    themeColorFilterColor = themeColor;
                }
                paint.setColorFilter(themeColorFilter);
            }
        } else {
            paint.setColorFilter(null);
        }

        int margin = (int)(inputControlsView.getSnappingSize() * (shape == Shape.CIRCLE || shape == Shape.SQUARE ? 1.65f : 0.85f) * scale);
        int halfSize = (int)((Math.min(width, height) - margin) * 0.5f);

        iconSrcRect.set(0, 0, icon.getWidth(), icon.getHeight());
        iconDstRect.set((int)(cx - halfSize), (int)(cy - halfSize), (int)(cx + halfSize), (int)(cy + halfSize));
        canvas.drawBitmap(icon, iconSrcRect, iconDstRect, paint);
        paint.setColorFilter(null);
        paint.setAlpha(255);
    }

    public JSONObject toJSONObject() {
        try {
            JSONObject elementJSONObject = new JSONObject();
            elementJSONObject.put("type", type.name());
            elementJSONObject.put("shape", shape.name());

            JSONArray bindingsJSONArray = new JSONArray();
            for (Binding binding : bindings) bindingsJSONArray.put(binding.name());

            elementJSONObject.put("bindings", bindingsJSONArray);
            elementJSONObject.put("scale", Float.valueOf(scale));
            if ((type == Type.STICK || type == Type.DYNAMIC_STICK) && deadZone != STICK_DEAD_ZONE)
                elementJSONObject.put("deadZone", deadZone);
            if (type == Type.DYNAMIC_STICK) {
                elementJSONObject.put("areaWidthRatio", areaWidthRatio);
                elementJSONObject.put("areaHeightRatio", areaHeightRatio);
                elementJSONObject.put("stickRadiusRatio", stickRadiusRatio);
            }
            elementJSONObject.put("x", (float)x / inputControlsView.getMaxWidth());
            elementJSONObject.put("y", (float)y / inputControlsView.getMaxHeight());
            elementJSONObject.put("toggleSwitch", toggleSwitch);
            elementJSONObject.put("text", text);
            elementJSONObject.put("iconId", iconId);
            if (opacity != 1.0f) elementJSONObject.put("opacity", opacity);
            if (customColor != 0) elementJSONObject.put("customColor", customColor);
            if (mouseMoveMode) elementJSONObject.put("mouseMoveMode", true);
            if (swipeable) elementJSONObject.put("swipeable", true);
            if (customIconPath != null) elementJSONObject.put("customIconPath", customIconPath);
            if (customThumbPath != null) elementJSONObject.put("customThumbPath", customThumbPath);

            if (type == Type.RANGE_BUTTON && range != null) {
                elementJSONObject.put("range", range.name());
                if (orientation != 0) elementJSONObject.put("orientation", orientation);
            }
            return elementJSONObject;
        }
        catch (JSONException e) {
            return null;
        }
    }

    public boolean isSwipeable() {
        return swipeable;
    }

    public void setSwipeable(boolean swipeable) {
        this.swipeable = swipeable;
    }

    public boolean isSwipeEnabled() {
        if (!swipeable) return false;
        if (type == Type.D_PAD) return true;
        return type == Type.BUTTON && !toggleSwitch && !mouseMoveMode;
    }

    public boolean isHoldingPointer(int pointerId) {
        return currentPointerId == pointerId;
    }

    public boolean containsPoint(float x, float y) {
        Rect bounds = getBoundingBox();
        if (!bounds.contains((int)(x + 0.5f), (int)(y + 0.5f))) return false;
        if (type == Type.BUTTON || type == Type.D_PAD || type == Type.STICK) {
            Bitmap skin = getVisibleControlSkin();
            if (skin != null) return hitInsideBitmap(skin, bounds, x, y);
        }
        return true;
    }

    private boolean isKeepButtonPressedAfterMinTime() {
        Binding binding = getBindingAt(0);
        return !toggleSwitch && (binding == Binding.GAMEPAD_BUTTON_L3 || binding == Binding.GAMEPAD_BUTTON_R3);
    }

    
    
    private void setButtonBindingsActive(boolean active) {
        for (int i = 0; i < bindings.length; i++) {
            if (bindings[i] != Binding.NONE) inputControlsView.handleInputEvent(bindings[i], active);
        }
    }

    public boolean handleTouchDown(int pointerId, float x, float y) {
        if (currentPointerId == -1 && containsPoint(x, y)) {
            currentPointerId = pointerId;
            if (type == Type.BUTTON) {
                if (mouseMoveMode) {
                    setButtonBindingsActive(true);
                    inputControlsView.getTouchpadView().mouseMove(x, y, MotionEvent.ACTION_DOWN);
                    invalidateSelf();
                    return true;
                }
                if (isKeepButtonPressedAfterMinTime()) touchTime = System.currentTimeMillis();
                if (!toggleSwitch || !selected) {
                    setButtonBindingsActive(true);
                }
                invalidateSelf();
                return true;
            }
            else if (type == Type.RANGE_BUTTON) {
                scroller.handleTouchDown(x, y);
                invalidateSelf();
                return true;
            }
            else {
                if (type == Type.TRACKPAD || type == Type.DYNAMIC_STICK) {
                    if (currentPosition == null) currentPosition = new PointF();
                    currentPosition.set(x, y);
                }
                if (type == Type.DYNAMIC_STICK) {
                    dynamicThumbX = x;
                    dynamicThumbY = y;
                }
                invalidateSelf();
                return handleTouchMove(pointerId, x, y);
            }
        }
        else return false;
    }

    private boolean usesNativeGamepadDPad() {
        return type == Type.D_PAD &&
               getBindingAt(0) == Binding.GAMEPAD_DPAD_UP &&
               getBindingAt(1) == Binding.GAMEPAD_DPAD_RIGHT &&
               getBindingAt(2) == Binding.GAMEPAD_DPAD_DOWN &&
               getBindingAt(3) == Binding.GAMEPAD_DPAD_LEFT;
    }

    public boolean handleTouchMove(int pointerId, float x, float y) {
        if (pointerId == currentPointerId && type == Type.BUTTON && mouseMoveMode) {
            inputControlsView.getTouchpadView().mouseMove(x, y, MotionEvent.ACTION_MOVE);
            return true;
        }
        else if (pointerId == currentPointerId && (type == Type.D_PAD || type == Type.STICK || type == Type.TRACKPAD || type == Type.DYNAMIC_STICK)) {
            float deltaX, deltaY;
            Rect boundingBox = getBoundingBox();
            float radius = boundingBox.width() * 0.5f;
            if (type == Type.TRACKPAD) {
                TouchpadView touchpadView = inputControlsView.getTouchpadView();
                if (currentPosition == null) currentPosition = new PointF();
                float[] deltaPoint = touchpadView.computeDeltaPoint(currentPosition.x, currentPosition.y, x, y);
                deltaX = deltaPoint[0];
                deltaY = deltaPoint[1];
                currentPosition.set(x, y);
            }
            else {
                float offsetX;
                float offsetY;
                if (type == Type.DYNAMIC_STICK) {
                    radius = getDynamicStickRadiusPixels();
                    offsetX = x - currentPosition.x;
                    offsetY = y - currentPosition.y;
                } else {
                    float localX = x - boundingBox.left;
                    float localY = y - boundingBox.top;
                    offsetX = localX - radius;
                    offsetY = localY - radius;
                }

                float distanceSquared = offsetX * offsetX + offsetY * offsetY;
                if (distanceSquared > radius * radius) {
                    float scale = radius / (float)Math.sqrt(distanceSquared);
                    offsetX *= scale;
                    offsetY *= scale;
                }

                deltaX = Mathf.clamp(offsetX / radius, -1, 1);
                deltaY = Mathf.clamp(offsetY / radius, -1, 1);
            }

            if (type == Type.STICK || type == Type.DYNAMIC_STICK) {
                if (currentPosition == null) currentPosition = new PointF();
                float visualX = type == Type.DYNAMIC_STICK ? currentPosition.x + deltaX * radius
                        : boundingBox.left + deltaX * radius + radius;
                float visualY = type == Type.DYNAMIC_STICK ? currentPosition.y + deltaY * radius
                        : boundingBox.top + deltaY * radius + radius;
                // Keep the analog values precise, but redraw only when the thumb
                // has moved by at least half a screen pixel.
                boolean redraw;
                if (type == Type.DYNAMIC_STICK) {
                    redraw = Math.abs(dynamicThumbX - visualX) >= 0.5f ||
                             Math.abs(dynamicThumbY - visualY) >= 0.5f;
                    if (redraw) {
                        invalidateDynamicThumb(dynamicThumbX, dynamicThumbY, visualX, visualY);
                        dynamicThumbX = visualX;
                        dynamicThumbY = visualY;
                    }
                } else {
                    redraw = Math.abs(currentPosition.x - visualX) >= 0.5f ||
                             Math.abs(currentPosition.y - visualY) >= 0.5f;
                    if (redraw) currentPosition.set(visualX, visualY);
                }
                float adjDeltaX = (Math.abs(deltaX) < Math.abs(deltaY) * STICK_CROSS_ZONE) ? 0 : deltaX;
                float adjDeltaY = (Math.abs(deltaY) < Math.abs(deltaX) * STICK_CROSS_ZONE) ? 0 : deltaY;
                
                Binding firstBinding = getBindingAt(0);
                if (firstBinding.isGamepad()) {
                    // Faster response for the invisible TEW2 camera zone, still sent as
                    // native right-stick axes (never converted to mouse movement).
                    float responseX = deltaX;
                    float responseY = deltaY;
                    if (type == Type.DYNAMIC_STICK && firstBinding == Binding.GAMEPAD_RIGHT_THUMB_UP) {
                        responseX = Mathf.clamp(deltaX * 2.2f, -1f, 1f);
                        responseY = Mathf.clamp(deltaY * 2.2f, -1f, 1f);
                    }
                    float magnitude = (float) Math.sqrt(responseX * responseX + responseY * responseY);
                    float finalX = 0;
                    float finalY = 0;

                    if (magnitude > deadZone) {
                        float normalizedX = responseX / magnitude;
                        float normalizedY = responseY / magnitude;
                        // Keep the legacy response at the default fixed-stick dead zone.
                        // Custom dead zones and the floating stick ramp smoothly from zero.
                        float responseStart = type == Type.STICK && deadZone == STICK_DEAD_ZONE
                                ? 0.01f : deadZone;
                        // The TEW2 touch sensitivity setting controls only the right camera stick.
                        // Keep movement (left stick) at its original response curve.
                        float touchSensitivity = firstBinding == Binding.GAMEPAD_RIGHT_THUMB_UP
                                ? androidx.preference.PreferenceManager
                                        .getDefaultSharedPreferences(inputControlsView.getContext())
                                        .getInt("tew2_touch_sensitivity", 100) / 100.0f
                                : 1.0f;
                        float scaledMagnitude = Math.max(0f, magnitude - responseStart)
                                * STICK_SENSITIVITY * Math.max(0.5f, Math.min(2.0f, touchSensitivity));
                        scaledMagnitude = Math.min(scaledMagnitude, 1.0f);
                        finalX = normalizedX * scaledMagnitude;
                        finalY = normalizedY * scaledMagnitude;
                    }

                    inputControlsView.handleStickInput(firstBinding, finalX, finalY);
                    for (byte i = 0; i < 4; i++) {
                        this.states[i] = true;
                    }
                } else {
                    final boolean up = adjDeltaY <= -deadZone;
                    final boolean right = adjDeltaX >= deadZone;
                    final boolean down = adjDeltaY >= deadZone;
                    final boolean left = adjDeltaX <= -deadZone;
                    for (byte i = 0; i < 4; i++) {
                        float value = i == 1 || i == 3 ? adjDeltaX : adjDeltaY;
                        Binding binding = getBindingAt(i);
                        boolean direction = i == 0 ? up : i == 1 ? right : i == 2 ? down : left;
                        boolean opposite = i == 0 ? down : i == 1 ? left : i == 2 ? up : right;
                        boolean state = binding.isMouseMove() ? (direction || opposite) : direction;
                        if (binding.isMouseMove() || states[i] != state) {
                            inputControlsView.handleInputEvent(binding, state, value);
                        }
                        this.states[i] = state;
                    }
                }
                if (redraw && type == Type.STICK) invalidateSelf();
                return true;
            }
            else if (type == Type.TRACKPAD) {
                
                Binding firstBinding = getBindingAt(0);
                if (firstBinding.isGamepad()) {
                    
                    if (interpolator == null) interpolator = new CubicBezierInterpolator();
                    interpolator.set(0.075f, 0.95f, 0.45f, 0.95f);
                    
                    float valueX = deltaX;
                    float valueY = deltaY;
                    if (Math.abs(valueX) > TRACKPAD_ACCELERATION_THRESHOLD) valueX *= STICK_SENSITIVITY;
                    if (Math.abs(valueY) > TRACKPAD_ACCELERATION_THRESHOLD) valueY *= STICK_SENSITIVITY;
                    
                    float interpX = interpolator.getInterpolation(Math.min(1.0f, Math.abs(valueX / TRACKPAD_MAX_SPEED)));
                    float interpY = interpolator.getInterpolation(Math.min(1.0f, Math.abs(valueY / TRACKPAD_MAX_SPEED)));
                    
                    float finalX = Mathf.clamp(interpX * Mathf.sign(valueX), -1, 1);
                    float finalY = Mathf.clamp(interpY * Mathf.sign(valueY), -1, 1);
                    
                    
                    inputControlsView.handleStickInput(firstBinding, finalX, finalY);
                    
                    
                    for (byte i = 0; i < 4; i++) {
                        this.states[i] = true;
                    }
                } else {
                    
                    int cursorDx = 0;
                    int cursorDy = 0;

                    for (byte i = 0; i < 4; i++) {
                        float value = (i == 1 || i == 3 ? deltaX : deltaY);
                        Binding binding = getBindingAt(i);
                        if (Math.abs(value) > TouchpadView.CURSOR_ACCELERATION_THRESHOLD) value *= TouchpadView.CURSOR_ACCELERATION;
                        if (binding == Binding.MOUSE_MOVE_LEFT || binding == Binding.MOUSE_MOVE_RIGHT) {
                            cursorDx = Mathf.roundPoint(value);
                        }
                        else if (binding == Binding.MOUSE_MOVE_UP || binding == Binding.MOUSE_MOVE_DOWN) {
                            cursorDy = Mathf.roundPoint(value);
                        }
                        else {
                            boolean activeDir = (i == 0 && deltaY <= -TRACKPAD_MIN_SPEED)
                                    || (i == 1 && deltaX >= TRACKPAD_MIN_SPEED)
                                    || (i == 2 && deltaY >= TRACKPAD_MIN_SPEED)
                                    || (i == 3 && deltaX <= -TRACKPAD_MIN_SPEED);
                            inputControlsView.handleInputEvent(binding, activeDir, value);
                            this.states[i] = activeDir;
                        }
                    }

                    if (cursorDx != 0 || cursorDy != 0)  {
                        XServer xServer = inputControlsView.getXServer();
                        if (xServer.isRelativeMouseMovement())
                            xServer.getWinHandler().mouseEvent(MouseEventFlags.MOVE, cursorDx, cursorDy, 0);
                        else
                            inputControlsView.getXServer().injectPointerMoveDelta(cursorDx, cursorDy);
                    }
                }
            }
            else {
                boolean dpadStateChanged = false;
                if (usesNativeGamepadDPad()) {
                    // Retain a direction until the finger moves slightly inside
                    // the threshold. This avoids rapid release/press oscillation.
                    final float releaseZone = DPAD_DEAD_ZONE - 0.05f;
                    final boolean up = deltaY <= -(states[0] ? releaseZone : DPAD_DEAD_ZONE);
                    final boolean right = deltaX >= (states[1] ? releaseZone : DPAD_DEAD_ZONE);
                    final boolean down = deltaY >= (states[2] ? releaseZone : DPAD_DEAD_ZONE);
                    final boolean left = deltaX <= -(states[3] ? releaseZone : DPAD_DEAD_ZONE);
                    if (states[0] == up && states[1] == right &&
                        states[2] == down && states[3] == left) return true;
                    inputControlsView.handleDPadInput(up, right, down, left);
                    this.states[0] = up;
                    this.states[1] = right;
                    this.states[2] = down;
                    this.states[3] = left;
                    dpadStateChanged = true;
                }
                else {
                    final boolean up = deltaY <= -DPAD_DEAD_ZONE;
                    final boolean right = deltaX >= DPAD_DEAD_ZONE;
                    final boolean down = deltaY >= DPAD_DEAD_ZONE;
                    final boolean left = deltaX <= -DPAD_DEAD_ZONE;
                    for (byte i = 0; i < 4; i++) {
                        float value = i == 1 || i == 3 ? deltaX : deltaY;
                        Binding binding = getBindingAt(i);
                        boolean state;
                        switch (i) {
                            case 0: state = up; break;
                            case 1: state = right; break;
                            case 2: state = down; break;
                            default: state = left; break;
                        }
                        if (binding.isMouseMove()) {
                            boolean opposite;
                            switch ((i + 2) % 4) {
                                case 0: opposite = up; break;
                                case 1: opposite = right; break;
                                case 2: opposite = down; break;
                                default: opposite = left; break;
                            }
                            state = state || opposite;
                        }
                        inputControlsView.handleInputEvent(binding, state, value);
                        dpadStateChanged |= this.states[i] != state;
                        this.states[i] = state;
                    }
                }
                if (dpadStateChanged) invalidateSelf();
                return true;
            }

            // The trackpad draws only its pressed state, updated on touch down/up.
            // Moving the finger changes the input, but not the trackpad artwork.
            return true;
        }
        else if (pointerId == currentPointerId && type == Type.RANGE_BUTTON) {
            scroller.handleTouchMove(x, y);
            invalidateSelf();
            return true;
        }
        else return false;
    }

    public boolean handleTouchUp(int pointerId) {
        if (pointerId == currentPointerId) {
            if (type == Type.BUTTON) {
                if (mouseMoveMode) {
                    inputControlsView.getTouchpadView().mouseMove(0, 0, MotionEvent.ACTION_UP);
                    setButtonBindingsActive(false);
                }
                else if (isKeepButtonPressedAfterMinTime() && touchTime != null) {
                    selected = (System.currentTimeMillis() - (long)touchTime) > BUTTON_MIN_TIME_TO_KEEP_PRESSED;
                    if (!selected) {
                        setButtonBindingsActive(false);
                    }
                    touchTime = null;
                }
                else if (!toggleSwitch || selected) {
                    setButtonBindingsActive(false);
                }

                if (!mouseMoveMode && toggleSwitch) {
                    selected = !selected;
                }
            }
            else if (type == Type.RANGE_BUTTON || type == Type.D_PAD || type == Type.STICK || type == Type.TRACKPAD || type == Type.DYNAMIC_STICK) {
                if ((type == Type.STICK || type == Type.DYNAMIC_STICK || type == Type.TRACKPAD) && getBindingAt(0).isGamepad()) {
                    inputControlsView.handleStickInput(getBindingAt(0), 0f, 0f);
                    for (byte i = 0; i < states.length; i++) states[i] = false;
                }
                else if (usesNativeGamepadDPad()) {
                    inputControlsView.handleDPadInput(false, false, false, false);
                    for (byte i = 0; i < states.length; i++) states[i] = false;
                }
                else {
                    for (byte i = 0; i < states.length; i++) {
                        if (states[i]) inputControlsView.handleInputEvent(getBindingAt(i), false);
                        states[i] = false;
                    }
                }

                if (type == Type.RANGE_BUTTON) {
                    scroller.handleTouchUp();
                }

                if (currentPosition != null) currentPosition = null;
                if (type == Type.DYNAMIC_STICK) {
                    dynamicThumbX = 0;
                    dynamicThumbY = 0;
                }
            }
            currentPointerId = -1;
            invalidateSelf();
            return true;
        }
        return false;
    }

    public PointF getCurrentPosition() {
        if (currentPosition == null) {
            currentPosition = new PointF(x, y); 
        }
        return currentPosition;
    }

    
    public void setCurrentPosition(float x, float y) {
        if (currentPosition == null) {
            currentPosition = new PointF();
        }
        currentPosition.set(x, y);
        
        invalidateSelf();
    }
}
