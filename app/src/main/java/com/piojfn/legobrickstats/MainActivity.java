package com.piojfn.legobrickstats;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 樂高積木統計 — 本機積木庫存統計 App。
 * 資料存在手機 SQLite，不上傳任何伺服器；可匯出 JSON 備份 / CSV 表格。
 */
public class MainActivity extends Activity {

    // ---------- 常數 ----------
    private static final int REQ_EXPORT = 1001;
    private static final int REQ_IMPORT = 1002;

    private static final int COLOR_RED = Color.parseColor("#C91A09");
    private static final int COLOR_YELLOW = Color.parseColor("#F2CD37");
    private static final int COLOR_BLUE = Color.parseColor("#0055BF");
    private static final int COLOR_GREEN = Color.parseColor("#237841");
    // 外觀色票：依深色/淺色在 onCreate 設定（預設跟隨系統）
    private int colorBg;
    private int colorCard;
    private int colorText;
    private int colorMuted;
    private int colorChip;
    private int colorAccentText;
    private int colorBar;
    private boolean darkMode;

    private static final String[] CATEGORIES = {
            "磚塊 Brick", "平板 Plate", "光面磚 Tile", "斜面 Slope", "圓形/圓柱",
            "科技零件 Technic", "人偶/配件", "車輪/載具", "門窗", "植物/自然",
            "特殊件", "其他"
    };

    private static final String[] COLORS = {
            "紅色", "藍色", "黃色", "綠色", "黑色", "白色", "灰色", "深灰色",
            "淺灰色", "橘色", "棕色", "粉紅色", "紫色", "透明", "金色", "銀色", "其他"
    };

    private static final String[] SORT_OPTIONS = {
            "最近更新", "數量多→少", "數量少→多", "名稱 A→Z"
    };

    // ---------- 資料模型 ----------
    static class Brick {
        long id;
        String partNo = "";
        String name = "";
        String category = "";
        String color = "";
        String size = "";
        int quantity;
        String location = "";
        String note = "";
        long updatedAt;
    }

    static class DbHelper extends SQLiteOpenHelper {
        DbHelper(Context context) {
            super(context, "lego_bricks.db", null, 1);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE bricks (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "part_no TEXT NOT NULL DEFAULT ''," +
                    "name TEXT NOT NULL DEFAULT ''," +
                    "category TEXT NOT NULL DEFAULT ''," +
                    "color TEXT NOT NULL DEFAULT ''," +
                    "size TEXT NOT NULL DEFAULT ''," +
                    "quantity INTEGER NOT NULL DEFAULT 0," +
                    "location TEXT NOT NULL DEFAULT ''," +
                    "note TEXT NOT NULL DEFAULT ''," +
                    "updated_at INTEGER NOT NULL DEFAULT 0)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            // v1，尚無升級需求
        }
    }

    // ---------- UI 元件 ----------
    private DbHelper dbHelper;
    private TextView totalPiecesTv;
    private TextView totalTypesTv;
    private TextView totalColorsTv;
    private TextView totalCategoriesTv;
    private EditText searchEt;
    private Spinner categorySpinner;
    private Spinner colorSpinner;
    private Spinner sortSpinner;
    private ListView listView;
    private TextView emptyTv;
    private Button sampleBtn;
    private BrickAdapter adapter;
    private final List<Brick> items = new ArrayList<>();
    private boolean suppressFilterEvents = false;

    private View rootView;
    private long currentDetailId = -1;

    private String pendingExportFormat = "json";
    private boolean pendingImportReplace = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        initTheme();
        dbHelper = new DbHelper(this);
        rootView = buildRootView();
        setContentView(rootView);
        refreshAll();
    }

    /** 外觀模式：system（預設，跟隨系統）/ light / dark，存在 SharedPreferences。 */
    private String themeMode() {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        return prefs.getString("theme_mode", "system");
    }

    private void initTheme() {
        String mode = themeMode();
        boolean systemDark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        darkMode = "dark".equals(mode) || ("system".equals(mode) && systemDark);
        setTheme(darkMode ? R.style.AppThemeDark : R.style.AppTheme);
        if (darkMode) {
            colorBg = Color.parseColor("#171512");
            colorCard = Color.parseColor("#26231F");
            colorText = Color.parseColor("#F5F0E6");
            colorMuted = Color.parseColor("#B8B0A0");
            colorChip = Color.parseColor("#3A352C");
            colorAccentText = Color.parseColor("#FF8A75");
            colorBar = Color.parseColor("#64B5F6");
        } else {
            colorBg = Color.parseColor("#F7F3EA");
            colorCard = Color.WHITE;
            colorText = Color.parseColor("#1B1B1B");
            colorMuted = Color.parseColor("#6B6B6B");
            colorChip = Color.parseColor("#EFE7D6");
            colorAccentText = COLOR_RED;
            colorBar = COLOR_BLUE;
        }
    }

    private String themeModeLabel() {
        switch (themeMode()) {
            case "light": return "淺色";
            case "dark": return "深色";
            default: return "跟隨系統";
        }
    }

    private void showThemeDialog() {
        String[] labels = {"跟隨系統（預設）", "淺色", "深色"};
        String[] values = {"system", "light", "dark"};
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(themeMode())) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("外觀")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    getSharedPreferences("settings", MODE_PRIVATE).edit()
                            .putString("theme_mode", values[which]).apply();
                    d.dismiss();
                    recreate();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------- 主畫面 ----------
    private View buildRootView() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colorBg);

        // 標題列
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(COLOR_RED);
        header.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView title = text("樂高積木統計", 24, Color.WHITE, true);
        TextView subtitle = text("記錄每一塊積木，數量一目了然", 13, Color.parseColor("#FFD9D2"), false);
        header.addView(title);
        header.addView(subtitle);
        root.addView(header);

        // 統計卡片列
        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.HORIZONTAL);
        cards.setPadding(dp(10), dp(10), dp(10), dp(2));
        totalPiecesTv = addStatCard(cards, "總片數");
        totalTypesTv = addStatCard(cards, "零件種類");
        totalColorsTv = addStatCard(cards, "顏色");
        totalCategoriesTv = addStatCard(cards, "類別");
        root.addView(cards);

        // 搜尋
        searchEt = new EditText(this);
        searchEt.setHint("搜尋名稱、編號、顏色、位置…");
        searchEt.setTextColor(colorText);
        searchEt.setHintTextColor(colorMuted);
        searchEt.setSingleLine(true);
        searchEt.setBackground(cardBackground(colorCard));
        searchEt.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.setMargins(dp(10), dp(8), dp(10), dp(4));
        searchEt.setLayoutParams(searchLp);
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { refreshList(); }
        });
        root.addView(searchEt);

        // 篩選列：類別 / 顏色 / 排序
        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setPadding(dp(10), dp(2), dp(10), dp(2));
        categorySpinner = makeSpinner(filterRow, 1f);
        colorSpinner = makeSpinner(filterRow, 1f);
        sortSpinner = makeSpinner(filterRow, 1f);
        sortSpinner.setAdapter(simpleAdapter(Arrays.asList(SORT_OPTIONS)));
        AdapterView.OnItemSelectedListener filterListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (!suppressFilterEvents) refreshList();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        };
        categorySpinner.setOnItemSelectedListener(filterListener);
        colorSpinner.setOnItemSelectedListener(filterListener);
        sortSpinner.setOnItemSelectedListener(filterListener);
        root.addView(filterRow);

        // 功能按鈕列
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(dp(10), dp(4), dp(10), dp(4));
        Button addBtn = actionButton("＋ 新增", COLOR_RED, Color.WHITE);
        addBtn.setOnClickListener(v -> showBrickForm(null));
        Button statsBtn = actionButton("統計圖", COLOR_BLUE, Color.WHITE);
        statsBtn.setOnClickListener(v -> showStatsDialog());
        Button exportBtn = actionButton("匯出", COLOR_GREEN, Color.WHITE);
        exportBtn.setOnClickListener(v -> showExportDialog());
        Button importBtn = actionButton("匯入", Color.parseColor("#555555"), Color.WHITE);
        importBtn.setOnClickListener(v -> showImportDialog());
        Button moreBtn = actionButton("更多", colorChip, colorText);
        moreBtn.setOnClickListener(v -> showMoreDialog());
        btnRow.addView(addBtn, weightLp(1.2f));
        btnRow.addView(statsBtn, weightLp(1f));
        btnRow.addView(exportBtn, weightLp(0.8f));
        btnRow.addView(importBtn, weightLp(0.8f));
        btnRow.addView(moreBtn, weightLp(0.8f));
        root.addView(btnRow);

        TextView hint = text("點一下看詳細，長按刪除；用 ＋ / － 快速改數量", 12, colorMuted, false);
        hint.setPadding(dp(14), dp(2), dp(14), dp(4));
        root.addView(hint);

        // 清單
        listView = new ListView(this);
        listView.setDividerHeight(dp(6));
        listView.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        listView.setPadding(dp(10), 0, dp(10), dp(10));
        listView.setClipToPadding(false);
        adapter = new BrickAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, pos, id) -> showBrickDetail(items.get(pos).id));
        listView.setOnItemLongClickListener((parent, view, pos, id) -> {
            confirmDelete(items.get(pos), null);
            return true;
        });
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 空狀態
        emptyTv = text("", 15, colorMuted, false);
        emptyTv.setGravity(Gravity.CENTER);
        emptyTv.setPadding(dp(16), dp(16), dp(16), dp(8));
        emptyTv.setVisibility(View.GONE);
        root.addView(emptyTv);

        sampleBtn = actionButton("先載入範例資料看看", COLOR_YELLOW, colorText);
        LinearLayout.LayoutParams sampleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sampleLp.gravity = Gravity.CENTER_HORIZONTAL;
        sampleLp.setMargins(0, 0, 0, dp(16));
        sampleBtn.setLayoutParams(sampleLp);
        sampleBtn.setVisibility(View.GONE);
        sampleBtn.setOnClickListener(v -> {
            insertSamples();
            refreshAll();
            Toast.makeText(this, "已載入範例資料，可在「更多」清空", Toast.LENGTH_SHORT).show();
        });
        root.addView(sampleBtn);

        return root;
    }

    private TextView addStatCard(LinearLayout parent, String label) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(cardBackground(colorCard));
        card.setPadding(dp(4), dp(8), dp(4), dp(8));
        TextView value = text("0", 20, colorText, true);
        value.setGravity(Gravity.CENTER);
        TextView name = text(label, 12, colorMuted, false);
        name.setGravity(Gravity.CENTER);
        card.addView(value);
        card.addView(name);
        LinearLayout.LayoutParams lp = weightLp(1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        parent.addView(card, lp);
        return value;
    }

    // ---------- 資料讀取與刷新 ----------
    private void refreshAll() {
        refreshFilterSpinners();
        refreshList();
        refreshHeaderStats();
    }

    private void refreshHeaderStats() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        totalPiecesTv.setText(String.valueOf(queryLong(db,
                "SELECT COALESCE(SUM(quantity),0) FROM bricks")));
        totalTypesTv.setText(String.valueOf(queryLong(db,
                "SELECT COUNT(*) FROM bricks")));
        totalColorsTv.setText(String.valueOf(queryLong(db,
                "SELECT COUNT(DISTINCT color) FROM bricks WHERE color <> ''")));
        totalCategoriesTv.setText(String.valueOf(queryLong(db,
                "SELECT COUNT(DISTINCT category) FROM bricks WHERE category <> ''")));
    }

    private long queryLong(SQLiteDatabase db, String sql) {
        try (Cursor c = db.rawQuery(sql, null)) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    private void refreshFilterSpinners() {
        suppressFilterEvents = true;
        String keepCategory = selectedText(categorySpinner);
        String keepColor = selectedText(colorSpinner);

        List<String> cats = new ArrayList<>();
        cats.add("全部類別");
        cats.addAll(distinctValues("category"));
        categorySpinner.setAdapter(simpleAdapter(cats));
        selectIfPresent(categorySpinner, keepCategory);

        List<String> cols = new ArrayList<>();
        cols.add("全部顏色");
        cols.addAll(distinctValues("color"));
        colorSpinner.setAdapter(simpleAdapter(cols));
        selectIfPresent(colorSpinner, keepColor);

        suppressFilterEvents = false;
    }

    private List<String> distinctValues(String column) {
        List<String> out = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.rawQuery(
                "SELECT DISTINCT " + column + " FROM bricks WHERE " + column +
                        " <> '' ORDER BY " + column, null)) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    private void refreshList() {
        String keyword = searchEt == null ? "" : searchEt.getText().toString().trim();
        String category = selectedText(categorySpinner);
        String color = selectedText(colorSpinner);
        String sort = selectedText(sortSpinner);

        StringBuilder where = new StringBuilder("1=1");
        List<String> args = new ArrayList<>();
        if (!keyword.isEmpty()) {
            where.append(" AND (name LIKE ? OR part_no LIKE ? OR category LIKE ?" +
                    " OR color LIKE ? OR size LIKE ? OR location LIKE ? OR note LIKE ?)");
            String like = "%" + keyword + "%";
            for (int i = 0; i < 7; i++) args.add(like);
        }
        if (category != null && !"全部類別".equals(category)) {
            where.append(" AND category = ?");
            args.add(category);
        }
        if (color != null && !"全部顏色".equals(color)) {
            where.append(" AND color = ?");
            args.add(color);
        }
        String orderBy;
        if ("數量多→少".equals(sort)) orderBy = "quantity DESC, name ASC";
        else if ("數量少→多".equals(sort)) orderBy = "quantity ASC, name ASC";
        else if ("名稱 A→Z".equals(sort)) orderBy = "name ASC, part_no ASC";
        else orderBy = "updated_at DESC, id DESC";

        items.clear();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.query("bricks", null, where.toString(),
                args.toArray(new String[0]), null, null, orderBy)) {
            while (c.moveToNext()) items.add(readBrick(c));
        }
        adapter.notifyDataSetChanged();

        long totalCount = queryLong(db, "SELECT COUNT(*) FROM bricks");
        if (items.isEmpty()) {
            emptyTv.setVisibility(View.VISIBLE);
            if (totalCount == 0) {
                emptyTv.setText("還沒有任何積木記錄。\n按「＋ 新增」開始，或先載入範例看看。");
                sampleBtn.setVisibility(View.VISIBLE);
            } else {
                emptyTv.setText("查無符合條件的積木，換個關鍵字或篩選試試。");
                sampleBtn.setVisibility(View.GONE);
            }
        } else {
            emptyTv.setVisibility(View.GONE);
            sampleBtn.setVisibility(View.GONE);
        }
    }

    private Brick readBrick(Cursor c) {
        Brick b = new Brick();
        b.id = c.getLong(c.getColumnIndexOrThrow("id"));
        b.partNo = c.getString(c.getColumnIndexOrThrow("part_no"));
        b.name = c.getString(c.getColumnIndexOrThrow("name"));
        b.category = c.getString(c.getColumnIndexOrThrow("category"));
        b.color = c.getString(c.getColumnIndexOrThrow("color"));
        b.size = c.getString(c.getColumnIndexOrThrow("size"));
        b.quantity = c.getInt(c.getColumnIndexOrThrow("quantity"));
        b.location = c.getString(c.getColumnIndexOrThrow("location"));
        b.note = c.getString(c.getColumnIndexOrThrow("note"));
        b.updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at"));
        return b;
    }

    private ContentValues toValues(Brick b) {
        ContentValues v = new ContentValues();
        v.put("part_no", b.partNo);
        v.put("name", b.name);
        v.put("category", b.category);
        v.put("color", b.color);
        v.put("size", b.size);
        v.put("quantity", b.quantity);
        v.put("location", b.location);
        v.put("note", b.note);
        v.put("updated_at", System.currentTimeMillis());
        return v;
    }

    private void changeQuantity(Brick b, int delta) {
        int next = Math.max(0, b.quantity + delta);
        if (next == b.quantity) return;
        b.quantity = next;
        ContentValues v = new ContentValues();
        v.put("quantity", next);
        v.put("updated_at", System.currentTimeMillis());
        dbHelper.getWritableDatabase().update("bricks", v, "id=?",
                new String[]{String.valueOf(b.id)});
        refreshList();
        refreshHeaderStats();
    }

    // ---------- 清單 Adapter ----------
    private class BrickAdapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return items.get(pos).id; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            Brick b = items.get(pos);
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(cardBackground(colorCard));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));

            // 顏色圓點
            View dot = new View(MainActivity.this);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(colorHex(b.color));
            dotBg.setStroke(dp(1), Color.parseColor("#CCCCCC"));
            dot.setBackground(dotBg);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(26), dp(26));
            dotLp.setMargins(0, 0, dp(12), 0);
            row.addView(dot, dotLp);

            // 中間資訊
            LinearLayout middle = new LinearLayout(MainActivity.this);
            middle.setOrientation(LinearLayout.VERTICAL);
            String titleText = !b.name.isEmpty() ? b.name : b.partNo;
            if (!b.partNo.isEmpty() && !b.name.isEmpty()) titleText += "  #" + b.partNo;
            middle.addView(text(titleText, 16, colorText, true));

            StringBuilder meta = new StringBuilder();
            appendMeta(meta, b.color);
            appendMeta(meta, b.size);
            appendMeta(meta, b.category);
            if (meta.length() > 0) middle.addView(text(meta.toString(), 13, colorMuted, false));

            StringBuilder extra = new StringBuilder();
            if (!b.location.isEmpty()) extra.append("📍 ").append(b.location);
            if (!b.note.isEmpty()) {
                if (extra.length() > 0) extra.append("　");
                extra.append(b.note);
            }
            if (extra.length() > 0) middle.addView(text(extra.toString(), 12, colorMuted, false));
            row.addView(middle, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            // 右邊數量與 +/-
            LinearLayout right = new LinearLayout(MainActivity.this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.CENTER);
            TextView qty = text(String.valueOf(b.quantity), 20, colorText, true);
            qty.setGravity(Gravity.CENTER);
            right.addView(qty);
            LinearLayout qtyBtns = new LinearLayout(MainActivity.this);
            qtyBtns.setOrientation(LinearLayout.HORIZONTAL);
            Button minus = smallButton("－");
            minus.setFocusable(false);
            minus.setOnClickListener(v -> changeQuantity(b, -1));
            Button plus = smallButton("＋");
            plus.setFocusable(false);
            plus.setOnClickListener(v -> changeQuantity(b, 1));
            qtyBtns.addView(minus);
            qtyBtns.addView(plus);
            right.addView(qtyBtns);
            row.addView(right);

            row.setOnClickListener(v -> showBrickDetail(b.id));
            row.setOnLongClickListener(v -> {
                confirmDelete(b, null);
                return true;
            });
            return row;
        }
    }

    private void appendMeta(StringBuilder sb, String value) {
        if (value == null || value.isEmpty()) return;
        if (sb.length() > 0) sb.append(" · ");
        sb.append(value);
    }

    // ---------- 詳細頁面 ----------
    private Brick findBrickById(long id) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.query("bricks", null, "id=?",
                new String[]{String.valueOf(id)}, null, null, null)) {
            return c.moveToFirst() ? readBrick(c) : null;
        }
    }

    private void showBrickDetail(long brickId) {
        Brick b = findBrickById(brickId);
        if (b == null) {
            backToList();
            return;
        }
        currentDetailId = brickId;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colorBg);

        // 頂欄：返回 + 標題
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(COLOR_RED);
        header.setPadding(dp(8), dp(10), dp(16), dp(10));
        Button backBtn = actionButton("← 返回", Color.TRANSPARENT, Color.WHITE);
        backBtn.setOnClickListener(v -> backToList());
        header.addView(backBtn);
        TextView headerTitle = text("積木詳細", 20, Color.WHITE, true);
        headerTitle.setPadding(dp(8), 0, 0, 0);
        header.addView(headerTitle);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(16));

        // 主卡：顏色圓點 + 名稱 + 編號
        LinearLayout mainCard = new LinearLayout(this);
        mainCard.setOrientation(LinearLayout.HORIZONTAL);
        mainCard.setGravity(Gravity.CENTER_VERTICAL);
        mainCard.setBackground(cardBackground(colorCard));
        mainCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        View dot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(colorHex(b.color));
        dotBg.setStroke(dp(1), Color.parseColor("#CCCCCC"));
        dot.setBackground(dotBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        dotLp.setMargins(0, 0, dp(16), 0);
        mainCard.addView(dot, dotLp);
        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(text(!b.name.isEmpty() ? b.name : b.partNo, 24, colorText, true));
        if (!b.partNo.isEmpty()) {
            titleCol.addView(text("零件編號 #" + b.partNo, 14, colorMuted, false));
        }
        mainCard.addView(titleCol);
        content.addView(mainCard);

        // 數量卡
        LinearLayout qtyCard = new LinearLayout(this);
        qtyCard.setOrientation(LinearLayout.VERTICAL);
        qtyCard.setGravity(Gravity.CENTER);
        qtyCard.setBackground(cardBackground(colorCard));
        qtyCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams qtyCardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qtyCardLp.setMargins(0, dp(12), 0, 0);
        qtyCard.setLayoutParams(qtyCardLp);
        qtyCard.addView(text("數量", 13, colorMuted, false));
        LinearLayout qtyRow = new LinearLayout(this);
        qtyRow.setOrientation(LinearLayout.HORIZONTAL);
        qtyRow.setGravity(Gravity.CENTER);
        Button minus = smallButton("－");
        minus.setTextSize(22);
        minus.setOnClickListener(v -> {
            changeQuantity(b, -1);
            showBrickDetail(brickId);
        });
        TextView qtyTv = text(String.valueOf(b.quantity), 40, colorText, true);
        qtyTv.setPadding(dp(24), 0, dp(24), 0);
        Button plus = smallButton("＋");
        plus.setTextSize(22);
        plus.setOnClickListener(v -> {
            changeQuantity(b, 1);
            showBrickDetail(brickId);
        });
        qtyRow.addView(minus);
        qtyRow.addView(qtyTv);
        qtyRow.addView(plus);
        qtyCard.addView(qtyRow);
        content.addView(qtyCard);

        // 資訊卡
        LinearLayout infoCard = new LinearLayout(this);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setBackground(cardBackground(colorCard));
        infoCard.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoLp.setMargins(0, dp(12), 0, 0);
        infoCard.setLayoutParams(infoLp);
        addDetailRow(infoCard, "類別", b.category);
        addDetailRow(infoCard, "顏色", b.color);
        addDetailRow(infoCard, "尺寸", b.size);
        addDetailRow(infoCard, "存放位置", b.location);
        addDetailRow(infoCard, "備註", b.note);
        String updated = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                .format(new Date(b.updatedAt));
        addDetailRow(infoCard, "最後更新", updated);
        content.addView(infoCard);

        // 編輯 / 刪除
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(16), 0, 0);
        Button editBtn = actionButton("編輯", COLOR_BLUE, Color.WHITE);
        editBtn.setOnClickListener(v -> showBrickForm(b, () -> showBrickDetail(brickId)));
        Button deleteBtn = actionButton("刪除", COLOR_RED, Color.WHITE);
        deleteBtn.setOnClickListener(v -> confirmDelete(b, this::backToList));
        btnRow.addView(editBtn, weightLp(1f));
        btnRow.addView(deleteBtn, weightLp(1f));
        content.addView(btnRow);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private void addDetailRow(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, dp(8));
        TextView labelTv = text(label, 14, colorMuted, false);
        row.addView(labelTv, new LinearLayout.LayoutParams(dp(96),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        boolean empty = value == null || value.isEmpty();
        row.addView(text(empty ? "（未填）" : value, 15,
                empty ? colorMuted : colorText, false));
        parent.addView(row);
    }

    private void backToList() {
        currentDetailId = -1;
        setContentView(rootView);
        refreshAll();
    }

    @Override
    public void onBackPressed() {
        if (currentDetailId != -1) {
            backToList();
        } else {
            super.onBackPressed();
        }
    }

    // ---------- 新增 / 編輯表單 ----------
    private void showBrickForm(Brick existing) { showBrickForm(existing, null); }

    private void showBrickForm(Brick existing, Runnable afterSave) {
        boolean isNew = existing == null;
        Brick draft = isNew ? new Brick() : existing;

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), dp(8));

        EditText nameEt = formField(form, "名稱（例如：2x4 磚塊）", draft.name);
        EditText partNoEt = formField(form, "零件編號（例如：3001，可留空）", draft.partNo);
        EditText sizeEt = formField(form, "尺寸（例如：2x4、1x2，可留空）", draft.size);

        form.addView(text("類別", 13, colorMuted, false));
        Spinner categorySp = formSpinner(form, CATEGORIES, draft.category);
        EditText customCategoryEt = formField(form, "自訂類別（選「其他」時填）",
                isPreset(CATEGORIES, draft.category) ? "" : draft.category);

        form.addView(text("顏色", 13, colorMuted, false));
        Spinner colorSp = formSpinner(form, COLORS, draft.color);
        EditText customColorEt = formField(form, "自訂顏色（選「其他」時填）",
                isPreset(COLORS, draft.color) ? "" : draft.color);

        form.addView(text("數量", 13, colorMuted, false));
        LinearLayout qtyRow = new LinearLayout(this);
        qtyRow.setOrientation(LinearLayout.HORIZONTAL);
        qtyRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText qtyEt = new EditText(this);
        qtyEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        qtyEt.setText(String.valueOf(isNew ? 1 : draft.quantity));
        qtyEt.setGravity(Gravity.CENTER);
        qtyEt.setSelectAllOnFocus(true);
        Button qtyMinus = smallButton("－");
        qtyMinus.setOnClickListener(v -> adjustQtyField(qtyEt, -1));
        Button qtyPlus = smallButton("＋");
        qtyPlus.setOnClickListener(v -> adjustQtyField(qtyEt, 1));
        qtyRow.addView(qtyMinus);
        qtyRow.addView(qtyEt, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        qtyRow.addView(qtyPlus);
        form.addView(qtyRow);

        EditText locationEt = formField(form, "存放位置（例如：A1 抽屜，可留空）", draft.location);
        EditText noteEt = formField(form, "備註（可留空）", draft.note);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(isNew ? "新增積木" : "編輯積木")
                .setView(scroll)
                .setNegativeButton("取消", null)
                .setPositiveButton("儲存", null);
        if (!isNew) {
            builder.setNeutralButton("刪除", (d, w) -> confirmDelete(existing, afterSave));
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    Brick b = new Brick();
                    b.id = draft.id;
                    b.name = nameEt.getText().toString().trim();
                    b.partNo = partNoEt.getText().toString().trim();
                    b.size = sizeEt.getText().toString().trim();
                    b.category = resolveChoice(categorySp, customCategoryEt);
                    b.color = resolveChoice(colorSp, customColorEt);
                    b.location = locationEt.getText().toString().trim();
                    b.note = noteEt.getText().toString().trim();
                    String qtyText = qtyEt.getText().toString().trim();
                    try {
                        b.quantity = qtyText.isEmpty() ? 0 : Integer.parseInt(qtyText);
                    } catch (NumberFormatException e) {
                        Toast.makeText(this, "數量要填數字", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (b.name.isEmpty() && b.partNo.isEmpty()) {
                        Toast.makeText(this, "名稱和零件編號至少填一個", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (b.quantity < 0) {
                        Toast.makeText(this, "數量不能是負數", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (isNew) {
                        Brick dup = findDuplicate(b);
                        if (dup != null) {
                            dialog.dismiss();
                            showMergeDialog(dup, b);
                            return;
                        }
                        dbHelper.getWritableDatabase().insert("bricks", null, toValues(b));
                        Toast.makeText(this, "已新增", Toast.LENGTH_SHORT).show();
                    } else {
                        dbHelper.getWritableDatabase().update("bricks", toValues(b),
                                "id=?", new String[]{String.valueOf(b.id)});
                        Toast.makeText(this, "已更新", Toast.LENGTH_SHORT).show();
                    }
                    dialog.dismiss();
                    refreshAll();
                    if (afterSave != null) afterSave.run();
                }));
        dialog.show();
    }

    private Brick findDuplicate(Brick b) {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql;
        String[] args;
        if (!b.partNo.isEmpty()) {
            sql = "SELECT * FROM bricks WHERE part_no=? AND color=? AND size=? LIMIT 1";
            args = new String[]{b.partNo, b.color, b.size};
        } else {
            sql = "SELECT * FROM bricks WHERE name=? AND color=? AND size=? LIMIT 1";
            args = new String[]{b.name, b.color, b.size};
        }
        try (Cursor c = db.rawQuery(sql, args)) {
            return c.moveToFirst() ? readBrick(c) : null;
        }
    }

    private void showMergeDialog(Brick existing, Brick incoming) {
        String label = !existing.name.isEmpty() ? existing.name : existing.partNo;
        new AlertDialog.Builder(this)
                .setTitle("已經有這款積木了")
                .setMessage("「" + label + "」（" + existing.color +
                        (existing.size.isEmpty() ? "" : " · " + existing.size) +
                        "）目前有 " + existing.quantity + " 塊。\n要把這次的 " +
                        incoming.quantity + " 塊合併進去嗎？")
                .setPositiveButton("合併數量", (d, w) -> {
                    changeQuantity(existing, incoming.quantity);
                    refreshAll();
                    Toast.makeText(this, "已合併，現在共 " +
                            (existing.quantity) + " 塊", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("仍新增一筆", (d, w) -> {
                    dbHelper.getWritableDatabase().insert("bricks", null, toValues(incoming));
                    refreshAll();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmDelete(Brick b, Runnable afterDelete) {
        String label = !b.name.isEmpty() ? b.name : b.partNo;
        new AlertDialog.Builder(this)
                .setTitle("刪除這筆記錄？")
                .setMessage("「" + label + "」共 " + b.quantity + " 塊，刪除後無法復原。")
                .setPositiveButton("刪除", (d, w) -> {
                    dbHelper.getWritableDatabase().delete("bricks", "id=?",
                            new String[]{String.valueOf(b.id)});
                    refreshAll();
                    if (afterDelete != null) afterDelete.run();
                    Toast.makeText(this, "已刪除", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void insertSamples() {
        Object[][] samples = {
                {"3001", "2x4 磚塊", "磚塊 Brick", "紅色", "2x4", 24, "A1 抽屜", "範例"},
                {"3003", "2x2 磚塊", "磚塊 Brick", "藍色", "2x2", 18, "A1 抽屜", "範例"},
                {"3020", "2x4 平板", "平板 Plate", "黃色", "2x4", 32, "A2 抽屜", "範例"},
                {"3068", "2x2 光面磚", "光面磚 Tile", "白色", "2x2", 12, "B1 盒", "範例"},
                {"3039", "2x2 斜面磚", "斜面 Slope", "黑色", "2x2", 8, "B1 盒", "範例"},
                {"4073", "1x1 圓形平板", "圓形/圓柱", "綠色", "1x1", 40, "C1 小盒", "範例"},
        };
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        for (Object[] s : samples) {
            Brick b = new Brick();
            b.partNo = (String) s[0];
            b.name = (String) s[1];
            b.category = (String) s[2];
            b.color = (String) s[3];
            b.size = (String) s[4];
            b.quantity = (Integer) s[5];
            b.location = (String) s[6];
            b.note = (String) s[7];
            db.insert("bricks", null, toValues(b));
        }
    }

    // ---------- 統計圖 ----------
    private void showStatsDialog() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        long total = queryLong(db, "SELECT COALESCE(SUM(quantity),0) FROM bricks");
        if (total == 0) {
            Toast.makeText(this, "還沒有資料，先新增幾塊積木吧", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(8));

        content.addView(text("總共 " + total + " 塊", 18, colorText, true));
        addStatsSection(content, "依顏色", "color", total);
        addStatsSection(content, "依類別", "category", total);
        addStatsSection(content, "數量最多的零件", null, total);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        new AlertDialog.Builder(this)
                .setTitle("統計圖")
                .setView(scroll)
                .setPositiveButton("關閉", null)
                .show();
    }

    private void addStatsSection(LinearLayout content, String title,
                                 String groupColumn, long total) {
        TextView heading = text(title, 15, colorAccentText, true);
        heading.setPadding(0, dp(14), 0, dp(6));
        content.addView(heading);

        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String sql;
        if (groupColumn != null) {
            sql = "SELECT " + groupColumn + " AS label, SUM(quantity) AS qty FROM bricks" +
                    " GROUP BY " + groupColumn + " ORDER BY qty DESC";
        } else {
            sql = "SELECT (CASE WHEN name <> '' THEN name ELSE part_no END) AS label," +
                    " quantity AS qty FROM bricks ORDER BY quantity DESC LIMIT 5";
        }
        List<String[]> rows = new ArrayList<>();
        long max = 1;
        try (Cursor c = db.rawQuery(sql, null)) {
            while (c.moveToNext()) {
                String label = c.getString(0);
                if (label == null || label.isEmpty()) label = "（未填）";
                long qty = c.getLong(1);
                rows.add(new String[]{label, String.valueOf(qty)});
                if (qty > max) max = qty;
            }
        }
        for (String[] row : rows) {
            long qty = Long.parseLong(row[1]);
            double pct = total > 0 ? qty * 100.0 / total : 0;

            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView labelTv = text(row[0], 13, colorText, false);
            labelTv.setSingleLine(true);
            line.addView(labelTv, new LinearLayout.LayoutParams(dp(96),
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout barWrap = new LinearLayout(this);
            barWrap.setOrientation(LinearLayout.HORIZONTAL);
            View bar = new View(this);
            GradientDrawable barBg = new GradientDrawable();
            barBg.setColor("color".equals(groupColumn) ? colorHex(row[0]) : colorBar);
            barBg.setCornerRadius(dp(4));
            bar.setBackground(barBg);
            barWrap.addView(bar, new LinearLayout.LayoutParams(0, dp(14),
                    Math.max(0.02f, (float) qty / max)));
            View spacer = new View(this);
            barWrap.addView(spacer, new LinearLayout.LayoutParams(0, dp(14),
                    Math.max(0f, 1f - (float) qty / max)));
            line.addView(barWrap, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView qtyTv = text(qty + "（" + String.format(Locale.US, "%.1f", pct) + "%）",
                    12, colorMuted, false);
            qtyTv.setPadding(dp(8), 0, 0, 0);
            line.addView(qtyTv);
            line.setPadding(0, dp(3), 0, dp(3));
            content.addView(line);
        }
    }

    // ---------- 更多 ----------
    private void showMoreDialog() {
        String[] options = {"外觀：" + themeModeLabel(), "載入範例資料", "清空全部資料", "關於這個 App"};
        new AlertDialog.Builder(this)
                .setTitle("更多")
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        showThemeDialog();
                    } else if (which == 1) {
                        insertSamples();
                        refreshAll();
                        Toast.makeText(this, "已載入範例資料", Toast.LENGTH_SHORT).show();
                    } else if (which == 2) {
                        new AlertDialog.Builder(this)
                                .setTitle("清空全部資料？")
                                .setMessage("所有積木記錄都會被刪掉，無法復原。建議先匯出 JSON 備份。")
                                .setPositiveButton("全部清空", (d2, w2) -> {
                                    dbHelper.getWritableDatabase().delete("bricks", null, null);
                                    refreshAll();
                                    Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show();
                                })
                                .setNegativeButton("取消", null)
                                .show();
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("樂高積木統計 v" + versionName())
                                .setMessage("記錄你的樂高積木庫存：零件編號、顏色、尺寸、數量、存放位置，" +
                                        "並自動統計總片數與顏色/類別分布。\n\n" +
                                        "資料只存在這支手機裡，不會上傳。換手機前請先用「匯出」存一份 JSON 備份，" +
                                        "再到新手機「匯入」。")
                                .setPositiveButton("知道了", null)
                                .show();
                    }
                })
                .show();
    }

    // ---------- 匯出 / 匯入 ----------
    private void showExportDialog() {
        String[] options = {"JSON 備份（可再匯入）", "CSV 表格（Excel 可開）"};
        new AlertDialog.Builder(this)
                .setTitle("匯出")
                .setItems(options, (d, which) -> {
                    pendingExportFormat = which == 0 ? "json" : "csv";
                    String date = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType(which == 0 ? "application/json" : "text/csv");
                    intent.putExtra(Intent.EXTRA_TITLE,
                            "LegoBrickStats-" + date + "." + pendingExportFormat);
                    startActivityForResult(intent, REQ_EXPORT);
                })
                .show();
    }

    private void showImportDialog() {
        String[] options = {"合併匯入（相同零件加數量）", "取代全部（先清空再匯入）"};
        new AlertDialog.Builder(this)
                .setTitle("匯入 JSON 備份")
                .setItems(options, (d, which) -> {
                    pendingImportReplace = which == 1;
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    startActivityForResult(intent, REQ_IMPORT);
                })
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT) {
            try {
                String content = "csv".equals(pendingExportFormat)
                        ? buildCsv() : buildJsonBackup();
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IllegalStateException("無法開啟檔案");
                    out.write(content.getBytes(StandardCharsets.UTF_8));
                }
                Toast.makeText(this, "匯出完成", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "匯出失敗：" + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_IMPORT) {
            try {
                String text = readAllText(uri);
                int count = importJson(text, pendingImportReplace);
                refreshAll();
                Toast.makeText(this, "匯入完成，共處理 " + count + " 筆", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "匯入失敗，檔案格式可能不對：" + e.getMessage(),
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private List<Brick> allBricks() {
        List<Brick> out = new ArrayList<>();
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor c = db.query("bricks", null, null, null, null, null, "id ASC")) {
            while (c.moveToNext()) out.add(readBrick(c));
        }
        return out;
    }

    private String buildJsonBackup() throws Exception {
        JSONArray arr = new JSONArray();
        for (Brick b : allBricks()) {
            JSONObject o = new JSONObject();
            o.put("part_no", b.partNo);
            o.put("name", b.name);
            o.put("category", b.category);
            o.put("color", b.color);
            o.put("size", b.size);
            o.put("quantity", b.quantity);
            o.put("location", b.location);
            o.put("note", b.note);
            arr.put(o);
        }
        JSONObject root = new JSONObject();
        root.put("app", "LegoBrickStats");
        root.put("version", 1);
        root.put("exported_at", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(new Date()));
        root.put("bricks", arr);
        return root.toString(2);
    }

    private String buildCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append('\ufeff'); // BOM，讓 Excel 正確顯示中文
        sb.append("零件編號,名稱,類別,顏色,尺寸,數量,存放位置,備註\n");
        for (Brick b : allBricks()) {
            sb.append(csvCell(b.partNo)).append(',')
                    .append(csvCell(b.name)).append(',')
                    .append(csvCell(b.category)).append(',')
                    .append(csvCell(b.color)).append(',')
                    .append(csvCell(b.size)).append(',')
                    .append(b.quantity).append(',')
                    .append(csvCell(b.location)).append(',')
                    .append(csvCell(b.note)).append('\n');
        }
        return sb.toString();
    }

    private String csvCell(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private String readAllText(Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("無法開啟檔案");
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private int importJson(String text, boolean replace) throws Exception {
        JSONArray arr;
        String trimmed = text.trim();
        if (trimmed.startsWith("[")) {
            arr = new JSONArray(trimmed);
        } else {
            arr = new JSONObject(trimmed).getJSONArray("bricks");
        }
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            if (replace) db.delete("bricks", null, null);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Brick b = new Brick();
                b.partNo = o.optString("part_no", "");
                b.name = o.optString("name", "");
                b.category = o.optString("category", "");
                b.color = o.optString("color", "");
                b.size = o.optString("size", "");
                b.quantity = Math.max(0, o.optInt("quantity", 0));
                b.location = o.optString("location", "");
                b.note = o.optString("note", "");
                if (b.name.isEmpty() && b.partNo.isEmpty()) continue;
                Brick dup = replace ? null : findDuplicate(b);
                if (dup != null) {
                    ContentValues v = new ContentValues();
                    v.put("quantity", dup.quantity + b.quantity);
                    v.put("updated_at", System.currentTimeMillis());
                    db.update("bricks", v, "id=?", new String[]{String.valueOf(dup.id)});
                } else {
                    db.insert("bricks", null, toValues(b));
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return arr.length();
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    // ---------- 小工具 ----------
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private GradientDrawable cardBackground(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(12));
        return bg;
    }

    private LinearLayout.LayoutParams weightLp(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private Button actionButton(String label, int bgColor, int textColor) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(14);
        btn.setAllCaps(false);
        btn.setBackground(cardBackground(bgColor));
        btn.setPadding(dp(6), dp(10), dp(6), dp(10));
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        return btn;
    }

    private Button smallButton(String label) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextSize(16);
        btn.setAllCaps(false);
        btn.setTextColor(colorText);
        btn.setBackground(cardBackground(colorChip));
        btn.setPadding(dp(10), dp(2), dp(10), dp(2));
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(2), dp(2), 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    private Spinner makeSpinner(LinearLayout parent, float weight) {
        Spinner spinner = new Spinner(this);
        spinner.setBackground(cardBackground(colorCard));
        spinner.setPadding(dp(6), dp(4), dp(6), dp(4));
        LinearLayout.LayoutParams lp = weightLp(weight);
        parent.addView(spinner, lp);
        return spinner;
    }

    private ArrayAdapter<String> simpleAdapter(List<String> values) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private String selectedText(Spinner spinner) {
        if (spinner == null || spinner.getSelectedItem() == null) return null;
        return spinner.getSelectedItem().toString();
    }

    private void selectIfPresent(Spinner spinner, String value) {
        if (value == null) return;
        ArrayAdapter<?> adapter = (ArrayAdapter<?>) spinner.getAdapter();
        if (adapter == null) return;
        for (int i = 0; i < adapter.getCount(); i++) {
            if (value.equals(String.valueOf(adapter.getItem(i)))) {
                spinner.setSelection(i);
                return;
            }
        }
    }

    private EditText formField(LinearLayout form, String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value == null ? "" : value);
        et.setSingleLine(true);
        form.addView(et);
        return et;
    }

    private Spinner formSpinner(LinearLayout form, String[] presets, String current) {
        List<String> values = new ArrayList<>(Arrays.asList(presets));
        Spinner spinner = new Spinner(this);
        spinner.setAdapter(simpleAdapter(values));
        if (current != null && values.contains(current)) {
            spinner.setSelection(values.indexOf(current));
        } else if (current != null && !current.isEmpty()) {
            // 自訂值：選「其他」，原值放在自訂欄位
            spinner.setSelection(values.indexOf("其他"));
        }
        form.addView(spinner);
        return spinner;
    }

    private boolean isPreset(String[] presets, String value) {
        if (value == null || value.isEmpty()) return true;
        for (String p : presets) if (p.equals(value)) return true;
        return false;
    }

    private String resolveChoice(Spinner spinner, EditText customEt) {
        String chosen = selectedText(spinner);
        String custom = customEt.getText().toString().trim();
        if ("其他".equals(chosen) && !custom.isEmpty()) return custom;
        return chosen == null ? "" : chosen;
    }

    private void adjustQtyField(EditText qtyEt, int delta) {
        int current;
        try {
            current = Integer.parseInt(qtyEt.getText().toString().trim());
        } catch (NumberFormatException e) {
            current = 0;
        }
        qtyEt.setText(String.valueOf(Math.max(0, current + delta)));
    }

    /** 依顏色名稱回傳顯示色（圓點與統計長條用）。 */
    private int colorHex(String colorName) {
        if (colorName == null) return Color.GRAY;
        switch (colorName) {
            case "紅色": return Color.parseColor("#C91A09");
            case "藍色": return Color.parseColor("#0055BF");
            case "黃色": return Color.parseColor("#F2CD37");
            case "綠色": return Color.parseColor("#237841");
            case "黑色": return Color.parseColor("#1B1B1B");
            case "白色": return Color.WHITE;
            case "灰色": return Color.parseColor("#6C6E68");
            case "深灰色": return Color.parseColor("#635F61");
            case "淺灰色": return Color.parseColor("#A0A5A9");
            case "橘色": return Color.parseColor("#FE8A18");
            case "棕色": return Color.parseColor("#582A12");
            case "粉紅色": return Color.parseColor("#FC97AC");
            case "紫色": return Color.parseColor("#81007B");
            case "透明": return Color.parseColor("#D9E4EC");
            case "金色": return Color.parseColor("#BBA53D");
            case "銀色": return Color.parseColor("#898788");
            default: return Color.parseColor("#9E9E9E");
        }
    }
}
