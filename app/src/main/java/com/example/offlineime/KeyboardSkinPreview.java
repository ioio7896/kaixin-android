package com.example.offlineime;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.util.SparseArray;
import android.view.View;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Miniature keyboard for skin, input, layout and sizing previews. */
final class KeyboardSkinPreview extends View {
    private static final String[] QWERTY = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final String[] NINE_CONTROLS = {"⌫", "重输", "分隔"};
    private static final String[] BOTTOM = {"符号", "123", "空格", "中/英", "发送"};
    private static final float[] BOTTOM_FRACTIONS = {0.12f, 0.14f, 0.46f, 0.12f, 0.16f};
    private static final String[] WORDS = {"你好", "开心", "输入", "汉字", "你", "好", "拟好", "您好", "李好"};
    private static final String[] TRADITIONAL_WORDS = {"你好", "開心", "輸入", "漢字", "你", "好", "擬好", "您好", "李好"};

    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF cardRect = new RectF();
    private final Rect wallpaperBounds = new Rect();
    private final Rect wallpaperSource = new Rect();
    private final Rect glyphBounds = new Rect();
    private final SparseArray<Drawable> icons = new SparseArray<>();
    private KeyboardTheme theme;
    private KeyCapDrawable letterFace, functionFace, spaceFace, actionFace;
    private CandidateTextStyle candidateStyle;
    private float keyFont, keyGap, keyRadius;
    private int heightDp, customBgDim;
    private boolean nine, traditional, showNineNumbers, showToolbar, showMode, showComposing, showNumberRow, tabletPcPreview;
    private boolean layoutOptions, inputOptions, previewsHeight, previewLandscape;
    private String code;
    private List<String> toolbar = Collections.emptyList();
    private int candidateCount;

    KeyboardSkinPreview(Context context) {
        this(context, KeyboardTheme.from(context, false));
    }

    KeyboardSkinPreview(Context context, KeyboardTheme theme) {
        super(context);
        setTheme(theme);
        previewLandscape = KeyboardPlacement.landscape(context);
        update(null, 0);
    }

    void setShowsLayoutOptions(boolean layoutOptions) {
        this.layoutOptions = layoutOptions;
        inputOptions = !layoutOptions;
        update(null, 0);
    }

    void setPreviewsHeight(boolean enabled) {
        previewsHeight = enabled;
        update(null, 0);
    }

    private boolean splitSample,fnSample,duplicateSample,rightShiftSample;
    private String centerSample;
    private boolean qwertz;
    private int sample=-1;
    private float touchX=-1,touchY=-1;
    private static final int[] DOWN={android.R.attr.state_pressed};
    private static final int[] UP={};
    private static final String[] ENGLISH={"hello","help","happy","home","how","here","hi","he","hey"};

    void setSample(int n){sample=n;update(null,0);}
    void preview(boolean dark,String key,int value){
        KeyboardTheme temp=KeyboardTheme.preview(getContext(),dark);
        if(key!=null)temp.adjust(key,value);
        setTheme(temp);
        update(key,value);
    }
    void enableInteraction(){
        sample=0;
        setClickable(true);
        setOnTouchListener((v,e)->{
            int type=e.getActionMasked();
            boolean down=type==0||type==2;
            touchX=down?e.getX():-1;
            touchY=down?e.getY():-1;
            if(type==1)performClick();
            invalidate();
            return true;
        });
    }

    void refresh(String key, int value) {
        setTheme(KeyboardTheme.from(getContext(), false));
        update(key, value);
    }

    private void setTheme(KeyboardTheme theme) {
        this.theme = theme;
        float scale = dp(0.70f);
        letterFace = new KeyCapDrawable(theme, scale);
        letterFace.setNormalStyle(false, false);
        functionFace = new KeyCapDrawable(theme, scale);
        functionFace.setNormalStyle(true, false);
        spaceFace = new KeyCapDrawable(theme, scale);
        spaceFace.setNormalStyle(false, true);
        actionFace = new KeyCapDrawable(theme, scale);
        actionFace.setAccentStyle();
    }

    private void update(String key, int value) {
        SharedPreferences preferences = SettingsRepository.preferences(getContext());
        Map<String, Object> values = new HashMap<>(preferences.getAll());
        if (key != null) values.put(key, value);
        candidateStyle = CandidateTextStyle.fromValues(values);
        keyFont = SettingsRepository.integer(values, KeyboardPlacement.pad(getContext())?"pad_font":"key_font", (int) theme.font);
        keyRadius = SettingsRepository.integer(values, KeyboardPlacement.pad(getContext())?"pad_radius":"key_radius", (int) theme.radius);
        keyGap = SettingsRepository.integer(values, KeyboardPlacement.pad(getContext())?"pad_gap":"key_gap", (int) theme.gap);
        customBgDim = KeyboardBackgroundStore.clampDimPercent(SettingsRepository.integer(values,
                KeyboardBackgroundStore.PREF_DIM, theme.customBgDim));
        letterFace.setRadius(keyRadius);
        functionFace.setRadius(keyRadius);
        spaceFace.setRadius(keyRadius);
        actionFace.setRadius(keyRadius);
        if ("key_height_landscape".equals(key)) previewLandscape = true;
        else if ("key_height".equals(key)) previewLandscape = false;
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        heightDp = previewLandscape ? SettingsRepository.integer(values, "key_height_landscape", tablet ? 300 : 220)
                : SettingsRepository.integer(values, "key_height", tablet ? 320 : KeyboardSizing.DEFAULT_HEIGHT);

        nine = "nine".equals(SettingsRepository.string(values, "default_layout", "qwerty"));
        qwertz=sample==1 && "qwertz".equals(preferences.getString("key_english_layout","qwerty"));
        if(sample>=0)nine=sample==2;
        traditional = "traditional".equals(SettingsRepository.string(values, "output_script", "simplified"));
        showNineNumbers = !"letters".equals(SettingsRepository.string(values, "nine_key_labels", "letters_numbers"));
        splitSample = !nine && KeyboardPlacement.split(getContext(),preferences);
        centerSample = splitSample?KeyboardPlacement.splitCenterPanel(getContext(),preferences):"empty";
        duplicateSample = preferences.getBoolean("pad_duplicate",false);
        rightShiftSample = preferences.getBoolean("pad_right_shift",true);
        tabletPcPreview = !nine && KeyboardPlacement.tabletPcLayout(getContext(),preferences);
        fnSample = tabletPcPreview && preferences.getBoolean("pad_functions",true) && KeyboardPlacement.height(getContext(),preferences)>=290;
        showNumberRow = !nine && (tabletPcPreview ? preferences.getBoolean("pad_numbers",true) : SettingsRepository.bool(values,"qwerty_number_row",false));
        showToolbar = !inputOptions && SettingsRepository.bool(values, "toolbar", true);
        showMode = SettingsRepository.bool(values, "show_mode", true);
        showComposing = inputOptions || layoutOptions && SettingsRepository.bool(values, "show_composing", true);
        code = nine ? "64426" : "xiaohe".equals(SettingsRepository.string(values, "pinyin_scheme", "full"))
                ? "nihk" : "ni hao";
        if(sample==1)code="hel";
        candidateCount = CandidatePaging.pageSize(SettingsRepository.integer(values, "candidate_count", 6));
        toolbar = showToolbar ? ToolbarConfig.actions(preferences) : Collections.emptyList();
        if (previewsHeight) {
            setContentDescription(getContext().getString(previewLandscape
                    ? R.string.settings_keyboard_preview_landscape : R.string.settings_keyboard_preview_portrait, heightDp));
            requestLayout();
        } else {
            setContentDescription(getContext().getString(nine
                    ? R.string.settings_keyboard_preview_nine : R.string.settings_keyboard_preview_qwerty));
        }
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int height = previewsHeight ? Math.round(dp(Math.max(128, Math.min(228, heightDp * 0.55f)))) : 0;
        setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(), widthSpec), resolveSize(height, heightSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float padding = getHeight()<dp(119)?dp(2):dp(5);
        float width = getWidth() - 2 * padding;
        if (width <= 0 || getHeight() <= 2 * padding) return;
        float header = Math.min(dp(Math.max(16, candidateStyle.barHeight(getContext()) * 0.43f)),
                getHeight() * 0.19f);

        cardRect.set(0, 0, getWidth(), getHeight());
        clipPath.rewind();
        clipPath.addRoundRect(cardRect, dp(10), dp(10), Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clipPath);
        Bitmap wallpaper = theme.hasCustomBackground ? KeyboardBackgroundStore.wallpaper(getContext(), theme) : null;
        if (wallpaper != null) {
            wallpaperBounds.set(0, 0, getWidth(), getHeight());
            KeyboardBackgroundStore.drawCenterCrop(canvas, wallpaper, wallpaperBounds,
                    theme.background, theme.wallpaperDim(customBgDim), paint, wallpaperSource);
        } else {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(theme.background);
            canvas.drawRect(cardRect, paint);
        }
        paint.setColor(theme.topDivider);
        canvas.drawRect(0, 0, getWidth(), Math.max(1f, dp(0.75f)), paint);

        float top = padding;
        if (showComposing && getHeight()>=dp(fnSample?200:130)) {
            float stripHeight = Math.min(dp(15), getHeight() * 0.12f);
            drawComposingOverlay(canvas, padding, top, width, stripHeight);
            top += stripHeight + dp(2);
        }
        if (showToolbar && getHeight()>=dp(fnSample?180:119)) {
            float height = Math.min(dp(18), getHeight() * 0.14f);
            drawToolbar(canvas, padding, top, width, height);
            top += height;
        }
        drawCandidates(canvas, padding, top, header, width);
        top += header;
        float rowHeight = (getHeight() - padding - top) / (4f+(showNumberRow?1:0)+(fnSample?1:0));
        if (rowHeight >= 2f) {
            if (nine) {
                drawNineKeys(canvas, padding, top, width, rowHeight);
                drawBottomRow(canvas, padding, getHeight() - padding - rowHeight, width, rowHeight);
            } else if (splitSample) {
                drawSplit(canvas,padding,top,width,rowHeight);
            } else if (tabletPcPreview) {
                if(fnSample){
                    String[] keys={"Esc","Ctrl","Alt","行首","行尾","↑","↓","Del","复制","粘贴","全选","重做"};
                    for(int i=0;i<keys.length;i++)drawKey(canvas,keys[i],"",padding+i*width/12,top,width/12,rowHeight,functionFace);
                    top+=rowHeight;
                }
                drawTabletPcQwerty(canvas, padding, top, width, rowHeight);
            } else {
                drawQwerty(canvas, padding, top, width, rowHeight);
                drawBottomRow(canvas, padding, getHeight() - padding - rowHeight, width, rowHeight);
            }
        }
        canvas.restoreToCount(save);
    }

    private void drawToolbar(Canvas canvas, float left, float top, float width, float height) {
        float cell = width / (toolbar.size() + 1);
        float iconSize = Math.min(cell * 0.60f, height * 0.86f);
        float y = top + height / 2f;
        for (int i = 0; i < toolbar.size(); i++) {
            String action = toolbar.get(i);
            float x = left + (i + 0.5f) * cell;
            if (showMode && "键盘布局".equals(action)) {
                float halfWidth = Math.min(cell * 0.42f, dp(12));
                paint.setColor(theme.candidateChipBackground);
                canvas.drawRoundRect(x - halfWidth, top, x + halfWidth, top + height, dp(4), dp(4), paint);
                paint.setTypeface(theme.keyTypeface());
                String mode = getContext().getString(nine ? R.string.settings_keyboard_mode_nine
                        : R.string.settings_keyboard_mode_qwerty);
                drawLabel(canvas, mode, x, top, halfWidth * 1.7f, height,
                        theme.candidateChipText, height * 0.56f);
            } else {
                drawIcon(canvas, ToolbarConfig.icon(action), x, y, iconSize, theme.toolbarIcon);
            }
        }
        float downX = left + width - cell / 2f;
        if (!toolbar.isEmpty()) {
            paint.setColor(theme.topDivider);
            canvas.drawRect(downX - cell / 2f, top + height * 0.2f,
                    downX - cell / 2f + Math.max(1f, dp(0.5f)), top + height * 0.8f, paint);
        }
        drawIcon(canvas, R.drawable.ic_toolbar_hide, downX, y, iconSize, theme.toolbarIcon);
    }

    private void drawComposingOverlay(Canvas canvas, float left, float top, float width, float height) {
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        float textSize = Math.min(dp(9.5f), height * 0.68f);
        paint.setTextSize(textSize);
        float chipWidth = Math.min(width * 0.45f, paint.measureText(code) + dp(12));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(KeyboardTheme.withAlpha(theme.key, theme.isDark ? 0xaa : 0xc4));
        canvas.drawRoundRect(left, top, left + chipWidth, top + height, height * 0.5f, height * 0.5f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(0.6f)));
        paint.setColor(KeyboardTheme.withAlpha(theme.text, theme.isDark ? 0x2c : 0x1c));
        canvas.drawRoundRect(left, top, left + chipWidth, top + height, height * 0.5f, height * 0.5f, paint);
        paint.setStyle(Paint.Style.FILL);
        drawLabel(canvas, code, left + chipWidth / 2f, top, chipWidth - dp(6), height,
                KeyboardTheme.readableText(theme.text, theme.background), textSize);
    }

    private void drawCandidates(Canvas canvas, float left, float top, float height, float width) {
        String[] words = sample==1 ? ENGLISH : traditional ? TRADITIONAL_WORDS : WORDS;
        float end = left + width;
        float textSize = Math.min(candidateStyle.textPx(getContext(), false) * 0.64f, height * 0.62f);
        float iconSize = Math.min(dp(14), height * 0.75f);
        drawIcon(canvas, R.drawable.ic_candidate_expand, end - iconSize / 2f, top + height / 2f,
                iconSize, theme.toolbarIcon);
        end -= iconSize + dp(2);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(textSize);
        float gap = dp(candidateStyle.barPaddingDp * 0.46f);
        int limit = inputOptions ? Math.min(candidateCount, words.length) : 4;
        for (int i = 0; i < limit; i++) {
            boolean first = i == 0;
            paint.setTypeface(candidateStyle.typeface(first, false));
            String number = candidateStyle.barNumbers ? (i + 1) + " " : "";
            float numberWidth = paint.measureText(number) * CandidateTextStyle.NUMBER_SCALE;
            float cellWidth = numberWidth + paint.measureText(words[i]) + gap * 2;
            if (left + cellWidth > end) break;
            boolean accented = first && candidateStyle.accentFirst(false);
            if (accented) {
                paint.setColor(theme.candidateHighlight);
                canvas.drawRoundRect(left + dp(1), top + dp(1), left + cellWidth - dp(1),
                        top + height - dp(1), dp(5), dp(5), paint);
            }
            paint.setColor(theme.candidateForeground(accented, false));
            float baseline = baseline(top, height);
            if (!number.isEmpty()) {
                paint.setTextSize(textSize * CandidateTextStyle.NUMBER_SCALE);
                canvas.drawText(number, left + gap, baseline, paint);
                paint.setTextSize(textSize);
            }
            canvas.drawText(words[i], left + gap + numberWidth, baseline, paint);
            left += cellWidth;
        }
    }

    private void drawQwerty(Canvas canvas, float left, float top, float width, float rowHeight) {
        float cell = width / 10f;
        if (showNumberRow) {
            drawLetterRow(canvas, "1234567890", left, top, cell, rowHeight);
            top += rowHeight;
        }
        drawLetterRow(canvas, qwertz?"qwertzuiop":QWERTY[0], left, top, cell, rowHeight);
        drawLetterRow(canvas, QWERTY[1], left + cell / 2f, top + rowHeight, cell, rowHeight);
        float third = top + 2f * rowHeight;
        drawKey(canvas, "⇧", "", left, third, cell * 1.5f, rowHeight, functionFace);
        drawLetterRow(canvas, qwertz?"yxcvbnm":QWERTY[2], left + cell * 1.5f, third, cell, rowHeight);
        drawKey(canvas, "⌫", "", left + cell * 8.5f, third, cell * 1.5f, rowHeight, functionFace);
    }

    private void drawSplit(Canvas canvas,float x,float y,float width,float height){
        String[] left={"qwert","asdfg","⇧"+(qwertz?"yxcv":"zxcv")+(duplicateSample?"b":""),"符数空"};
        String[] right={qwertz?"zuiop":"yuiop","hjkl，","bnm"+(rightShiftSample?"⇧":"？")+"⌫","空。中↵"};
        String[] center="numpad".equals(centerSample)?new String[]{"123","456","789",".0⌫"}:
            "trackpad".equals(centerSample)?new String[]{"↔","触控板","选择","↔"}:
            "arrows".equals(centerSample)?new String[]{"首尾","↑↓","←→","选择"}:
            "edit".equals(centerSample)?new String[]{"撤销","复制","粘贴","选择"}:new String[]{"","","",""};
        float gap=KeyboardPlacement.splitGap(SettingsRepository.preferences(getContext()));
        if(!"empty".equals(centerSample))gap=Math.max(2.6f,gap);
        float side=width*5.5f/(11+gap);
        if(showNumberRow){
            drawLetterRow(canvas,"12345",x,y,side/5,height);
            drawLetterRow(canvas,"67890",x+width-side,y,side/5,height);
            y+=height;
        }
        for(int i=0;i<4;i++){
            drawLetterRow(canvas,left[i],x,y,side/left[i].length(),height);
            drawLetterRow(canvas,right[i],x+width-side,y,side/right[i].length(),height);
            if(!center[i].isEmpty())drawKey(canvas,center[i],"",x+side,y,width-2*side,height,functionFace);
            y+=height;
        }
    }

    private void drawTabletPcQwerty(Canvas canvas, float left, float top, float width, float rowHeight) {
        float unit = width / 12.5f;
        if(showNumberRow){
        drawLetterRow(canvas, "1234567890", left, top, unit, rowHeight);
        drawKey(canvas, "-", "", left + unit * 10f, top, unit * 1.25f, rowHeight, letterFace);
        drawKey(canvas, "=", "", left + unit * 11.25f, top, unit * 1.25f, rowHeight, letterFace);

        } else top-=rowHeight;
        float r1 = top + rowHeight;
        drawKey(canvas, "Tab", "", left, r1, unit * 1.0f, rowHeight, functionFace);
        drawLetterRow(canvas, qwertz?"qwertzuiop":QWERTY[0], left + unit * 1.0f, r1, unit, rowHeight);
        drawKey(canvas, "⌫", "", left + unit * 11.0f, r1, unit * 1.5f, rowHeight, functionFace);

        float r2 = top + 2f * rowHeight;
        drawKey(canvas, "Caps", "", left, r2, unit * 1.25f, rowHeight, functionFace);
        drawLetterRow(canvas, QWERTY[1], left + unit * 1.25f, r2, unit, rowHeight);
        drawKey(canvas, "，", "", left + unit * 10.25f, r2, unit * 0.95f, rowHeight, letterFace);
        drawKey(canvas, "发送", "", left + unit * 11.2f, r2, unit * 1.3f, rowHeight, actionFace);

        float r3 = top + 3f * rowHeight;
        drawKey(canvas, "⇧", "", left, r3, unit * 1.55f, rowHeight, functionFace);
        drawLetterRow(canvas, qwertz?"yxcvbnm":QWERTY[2], left + unit * 1.55f, r3, unit, rowHeight);
        drawKey(canvas, "。", "", left + unit * 8.55f, r3, unit * 1.15f, rowHeight, letterFace);
        drawKey(canvas, "？", "", left + unit * 9.70f, r3, unit * 1.15f, rowHeight, letterFace);
        drawKey(canvas, "⇧", "", left + unit * 10.85f, r3, unit * 1.65f, rowHeight, functionFace);

        float r4 = top + 4f * rowHeight;
        float x = left;
        String[] labels = {"符号", "123", "撤销", "空格", "中/英", "←", "→", "收起"};
        float[] weights = {1.15f, 1.10f, 1.15f, 4.75f, 1.20f, 1.00f, 1.00f, 1.15f};
        for (int i = 0; i < labels.length; i++) {
            float w = unit * weights[i];
            drawKey(canvas, labels[i], "", x, r4, w, rowHeight, i == 3 ? spaceFace : functionFace);
            x += w;
        }
    }

    private void drawLetterRow(Canvas canvas, String letters, float left, float top, float cell, float rowHeight) {
        for (int i = 0; i < letters.length(); i++) {
            drawKey(canvas, letters.substring(i, i + 1), "", left + i * cell, top, cell, rowHeight, letterFace);
        }
    }

    private void drawNineKeys(Canvas canvas, float left, float top, float width, float rowHeight) {
        float side = width * 0.15f;
        float cell = (width - 2 * side) / 3f;
        float railInset = dp(1.5f);
        float railTop = top + railInset;
        float slotHeight = (3 * rowHeight - 2 * railInset) / 4f;
        paint.setColor(theme.functionSurface);
        canvas.drawRoundRect(left + railInset, railTop, left + side - railInset,
                railTop + slotHeight * 4f, dp(4), dp(4), paint);
        for (int slot = 0; slot < 4; slot++) {
            float slotTop = railTop + slot * slotHeight;
            if (slot > 0) {
                paint.setColor(theme.topDivider);
                canvas.drawRect(left + dp(3), slotTop, left + side - dp(3), slotTop + 1f, paint);
            }
            String symbol = KeyboardView.NINE_IDLE_SYMBOLS[slot];
            paint.setTypeface(theme.keyTypeface());
            paint.setTextSize(Math.min(dp(12), slotHeight * 0.65f));
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setColor(theme.keyForeground(true, false));
            paint.getTextBounds(symbol, 0, symbol.length(), glyphBounds);
            canvas.drawText(symbol, left + (side - glyphBounds.width()) / 2f - glyphBounds.left,
                    slotTop + (slotHeight + glyphBounds.height()) / 2f - glyphBounds.bottom, paint);
        }
        for (int row = 0; row < KeyboardView.NINE_KEY_LABELS.length; row++) {
            float y = top + rowHeight * row;
            for (int column = 0; column < 3; column++) {
                String label = KeyboardView.NINE_KEY_LABELS[row][column];
                int split = label.indexOf('\n');
                drawKey(canvas, label.substring(split + 1), showNineNumbers ? label.substring(0, split) : "",
                        left + side + cell * column, y, cell, rowHeight, letterFace);
            }
            drawKey(canvas, NINE_CONTROLS[row], "", left + width - side, y, side, rowHeight, functionFace);
        }
    }

    private void drawBottomRow(Canvas canvas, float left, float top, float width, float height) {
        for (int i = 0; i < BOTTOM.length; i++) {
            float cell = width * BOTTOM_FRACTIONS[i];
            KeyCapDrawable face = i == 2 ? spaceFace : i == BOTTOM.length - 1 ? actionFace : functionFace;
            drawKey(canvas, BOTTOM[i], "", left, top, cell, height, face);
            left += cell;
        }
    }

    private void drawKey(Canvas canvas, String label, String hint, float left, float top,
                         float width, float height, KeyCapDrawable face) {
        float gapX = Math.min(dp(keyGap * (nine ? 0.6f : 0.48f)), width * 0.18f);
        float gapY = Math.min(dp(keyGap * (nine ? 0.6f : 0.75f)), height * (getHeight()<dp(119)?.09f:.16f));
        face.setBounds(Math.round(left + gapX), Math.round(top + gapY),
                Math.round(left + width - gapX), Math.round(top + height - gapY));
        boolean active=touchX>=left&&touchX<left+width&&touchY>=top&&touchY<top+height;
        if(isClickable())face.setState(active?DOWN:UP);
        if(active){
            canvas.save();
            float factor=1f-.045f*theme.getMotion();
            canvas.scale(factor,factor,left+width/2f,top+height/2f);
        }
        face.draw(canvas);
        if(active)canvas.restore();
        int color = face == actionFace ? theme.accentForeground
                : theme.keyForeground(face == functionFace, face == spaceFace);
        float textY = top + face.faceOffset(active);
        float glyphHeight = height - 2 * gapY;
        float maxWidth = Math.max(0f, width - 2 * gapX - dp(2));
        float x = left + width / 2f;
        int icon = "⌫".equals(label) ? R.drawable.ic_key_backspace : "⇧".equals(label) ? R.drawable.ic_key_shift : 0;
        if (icon != 0) {
            drawIcon(canvas, icon, x, textY + height / 2f, Math.min(glyphHeight * 0.74f, maxWidth), color);
            return;
        }
        float textSize = Math.min(dp(keyFont * 0.58f), glyphHeight * 0.58f);
        paint.setTypeface(theme.keyTypeface());
        if (hint.isEmpty() || glyphHeight < dp(12)) {
            drawLabel(canvas, label, x, textY, maxWidth, height, color, textSize);
        } else {
            drawLabel(canvas, hint, x, textY, maxWidth, height * 0.44f,
                    theme.keySecondaryForeground(face == functionFace, face == spaceFace), textSize * 0.66f);
            drawLabel(canvas, label, x, textY + height * 0.34f, maxWidth, height * 0.60f, color, textSize);
        }
    }

    private void drawLabel(Canvas canvas, String label, float x, float y, float maxWidth,
                           float height, int color, float textSize) {
        if (maxWidth <= 0 || textSize <= 0) return;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(textSize);
        float width = paint.measureText(label);
        if (width > maxWidth) paint.setTextSize(textSize * maxWidth / width);
        paint.setColor(color);
        canvas.drawText(label, x, baseline(y, height), paint);
    }

    private void drawIcon(Canvas canvas, int resource, float x, float y, float size, int color) {
        if (size <= 0) return;
        Drawable icon = icons.get(resource);
        if (icon == null) {
            icon = getContext().getDrawable(resource);
            if (icon == null) return;
            icon = icon.mutate();
            icons.put(resource, icon);
        }
        float half = size * 0.5f;
        icon.setTint(color);
        icon.setBounds(Math.round(x - half), Math.round(y - half), Math.round(x + half), Math.round(y + half));
        icon.draw(canvas);
    }

    private float baseline(float top, float height) {
        return top + height / 2 - (paint.ascent() + paint.descent()) / 2;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
