package com.example.offlineime;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Recycles visible grid rows with precomputed cell models, press feedback,
 * subtle skin-tone corner indicators, and lightweight section headers.
 */
final class EmojiGridAdapter extends BaseAdapter {
    private static final int VIEW_TYPE_TILES = 0;
    private static final int VIEW_TYPE_SECTION = 1;

    private final Context context;
    private final EmojiCatalog catalog;
    private final SharedPreferences prefs;
    private final KeyboardTheme theme;
    private final Consumer<String> commit;
    private final BiConsumer<View, String> menu;
    private final List<Row> rows = new ArrayList<>();
    private final float density;
    private final int pressedColor;
    private final int indicatorColor;

    private final View.OnClickListener tileClickListener;
    private final View.OnLongClickListener tileLongClickListener;

    private static final class Cell {
        final String rawGlyph;
        final String output;
        final String description;
        final boolean hasTones;

        Cell(String rawGlyph, String output, String description, boolean hasTones) {
            this.rawGlyph = rawGlyph;
            this.output = output;
            this.description = description;
            this.hasTones = hasTones;
        }
    }

    private static final class Row {
        final String sectionTitle;
        final List<Cell> cells;
        final int columns, height;
        final boolean wide;

        Row(String sectionTitle) {
            this.sectionTitle = sectionTitle;
            this.cells = null;
            this.columns = 1;
            this.height = 28;
            this.wide = false;
        }

        Row(List<Cell> cells, int columns, int height, boolean wide) {
            this.sectionTitle = null;
            this.cells = cells;
            this.columns = columns;
            this.height = height;
            this.wide = wide;
        }

        boolean isSection() { return sectionTitle != null; }
    }

    EmojiGridAdapter(Context context, EmojiCatalog catalog, SharedPreferences prefs, KeyboardTheme theme,
                     Consumer<String> commit, BiConsumer<View, String> menu) {
        this.context = context;
        this.catalog = catalog;
        this.prefs = prefs;
        this.theme = theme;
        this.commit = commit;
        this.menu = menu;
        this.density = context.getResources().getDisplayMetrics().density;
        this.pressedColor = blendAlpha(theme.accent, 0.20f);
        this.indicatorColor = blendAlpha(theme.text, 0.36f);
        this.tileClickListener = view -> {
            Object tag = view.getTag();
            if (tag instanceof Cell) this.commit.accept(((Cell) tag).output);
        };
        this.tileLongClickListener = view -> {
            Object tag = view.getTag();
            if (tag instanceof Cell) {
                this.menu.accept(view, ((Cell) tag).rawGlyph);
                return true;
            }
            return false;
        };
    }

    void submit(List<String> values, int width) {
        rows.clear();
        for (int from = 0; from < values.size(); ) {
            String first = values.get(from);
            if (EmojiCatalog.isSectionHeader(first)) {
                rows.add(new Row(EmojiCatalog.sectionTitle(first)));
                from++;
                continue;
            }
            boolean wide = EmojiCatalog.isWideTile(first);
            int columns = wide ? Math.max(1, Math.min(4, width / 135))
                    : Math.max(1, Math.min(14, width / 42));
            int end = from + 1;
            while (end < values.size() && end - from < columns
                    && !EmojiCatalog.isSectionHeader(values.get(end))
                    && EmojiCatalog.isWideTile(values.get(end)) == wide) {
                end++;
            }
            List<Cell> cells = new ArrayList<>(end - from);
            for (int i = from; i < end; i++) {
                String glyph = values.get(i);
                String output = EmojiPreferences.preferred(prefs, catalog, glyph);
                cells.add(new Cell(glyph, output, catalog.description(output), catalog.hasToneChoices(glyph)));
            }
            int height = wide ? 44 : Math.max(40, Math.min(48, width / columns));
            rows.add(new Row(cells, columns, height, wide));
            from = end;
        }
        notifyDataSetChanged();
    }

    @Override public int getViewTypeCount() { return 2; }
    @Override public int getItemViewType(int position) {
        return rows.get(position).isSection() ? VIEW_TYPE_SECTION : VIEW_TYPE_TILES;
    }
    @Override public boolean isEnabled(int position) { return !rows.get(position).isSection(); }
    @Override public int getCount() { return rows.size(); }
    @Override public Object getItem(int position) { return rows.get(position); }
    @Override public long getItemId(int position) { return position; }

    @Override public View getView(int position, View recycled, ViewGroup parent) {
        Row row = rows.get(position);
        if (row.isSection()) {
            TextView header = recycled instanceof TextView ? (TextView) recycled : new TextView(context);
            ensureRowHeight(header, dp(row.height));
            header.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            header.setPadding(dp(8), dp(4), dp(8), dp(2));
            header.setTextSize(11.5f);
            header.setTextColor(blendAlpha(theme.text, 0.62f));
            header.setText(row.sectionTitle);
            return header;
        }

        LinearLayout line = recycled instanceof LinearLayout ? (LinearLayout) recycled : new LinearLayout(context);
        ensureRowHeight(line, dp(row.height));
        while (line.getChildCount() < row.columns) {
            EmojiTileView tile = new EmojiTileView(context, indicatorColor, density);
            tile.setGravity(Gravity.CENTER);
            tile.setMaxLines(2);
            tile.setBackground(createPressableBackground());
            tile.setOnClickListener(tileClickListener);
            tile.setOnLongClickListener(tileLongClickListener);
            AccessibilitySupport.longClick(tile, "选择肤色、收藏或调整顺序");
            line.addView(tile, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        while (line.getChildCount() > row.columns) line.removeViewAt(line.getChildCount() - 1);

        int textPad = row.wide ? dp(3) : 0;
        float textSize = row.wide ? 15f : 23f;
        for (int i = 0; i < row.columns; i++) {
            EmojiTileView tile = (EmojiTileView) line.getChildAt(i);
            if (i >= row.cells.size()) {
                tile.setTag(null);
                tile.setHasToneIndicator(false);
                tile.setVisibility(View.INVISIBLE);
                continue;
            }
            Cell cell = row.cells.get(i);
            tile.setTag(cell);
            tile.setVisibility(View.VISIBLE);
            tile.setText(cell.output);
            tile.setTextSize(textSize);
            tile.setPadding(textPad, 0, textPad, 0);
            tile.setTextColor(theme.text);
            tile.setContentDescription(cell.description);
            tile.setHasToneIndicator(cell.hasTones);
        }
        return line;
    }

    private void ensureRowHeight(View view, int heightPx) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp instanceof AbsListView.LayoutParams) {
            if (lp.height != heightPx) {
                lp.height = heightPx;
                view.setLayoutParams(lp);
            }
        } else {
            view.setLayoutParams(new AbsListView.LayoutParams(-1, heightPx));
        }
    }

    private StateListDrawable createPressableBackground() {
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(pressedColor);
        pressed.setCornerRadius(dp(8));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        return states;
    }

    private static int blendAlpha(int color, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(255f * alpha)));
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color));
    }

    private int dp(int size) {
        return Math.round(size * density);
    }

    /** Lightweight TextView that draws a tiny bottom-right corner triangle for skin-tone emojis. */
    private static final class EmojiTileView extends TextView {
        private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path triangle = new Path();
        private final float cornerSize;
        private final float cornerInset;
        private boolean hasToneIndicator;

        EmojiTileView(Context context, int indicatorColor, float density) {
            super(context);
            indicatorPaint.setColor(indicatorColor);
            indicatorPaint.setStyle(Paint.Style.FILL);
            cornerSize = 4.5f * density;
            cornerInset = 3.5f * density;
        }

        void setHasToneIndicator(boolean show) {
            if (hasToneIndicator != show) {
                hasToneIndicator = show;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!hasToneIndicator) return;
            float right = getWidth() - cornerInset;
            float bottom = getHeight() - cornerInset;
            triangle.rewind();
            triangle.moveTo(right, bottom);
            triangle.lineTo(right - cornerSize, bottom);
            triangle.lineTo(right, bottom - cornerSize);
            triangle.close();
            canvas.drawPath(triangle, indicatorPaint);
        }
    }
}
