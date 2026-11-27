package com.feather.earphone;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.feather.earphone.core.Prefs;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 이어폰으로 보낼 앱 고르기 */
public class AppPickerActivity extends Activity {
    private static final class Item {
        String pkg;
        String label;
        Drawable icon;
        boolean suggested;
    }

    private final List<Item> all = new ArrayList<>();
    private final List<Item> shown = new ArrayList<>();
    private Set<String> selected;
    private Prefs prefs;
    private BaseAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        selected = new HashSet<>(prefs.targets());
        Ui.edgeToEdgeColors(this);

        // 바깥 틀은 상태 표시줄·내비게이션 바 여백만 맡고, 안쪽에 우리 여백을 줌
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        frame.setFitsSystemWindows(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        root.setPadding(p, Ui.dp(this, 20), p, 0);
        root.addView(Ui.text(this, "앱 고르기", 24, Ui.TEXT, true));
        TextView d = Ui.text(this, "체크한 앱의 소리가 이어폰으로 가요", 14, Ui.SUB, false);
        d.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        root.addView(d);

        EditText search = new EditText(this);
        search.setHint("앱 이름 검색");
        search.setTypeface(Ui.regular(this));
        search.setSingleLine(true);
        search.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 14)));
        search.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 12));
        root.addView(search, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 24));
        list.setClipToPadding(false);
        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int i) {
                return shown.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                Item it = shown.get(i);
                LinearLayout r = Ui.row(AppPickerActivity.this);
                r.setBackground(Ui.round(Ui.CARD, Ui.dp(AppPickerActivity.this, 14)));
                int pp = Ui.dp(AppPickerActivity.this, 12);
                r.setPadding(pp, pp, pp, pp);
                ImageView icon = new ImageView(AppPickerActivity.this);
                icon.setImageDrawable(it.icon);
                int s = Ui.dp(AppPickerActivity.this, 36);
                r.addView(icon, new LinearLayout.LayoutParams(s, s));
                LinearLayout texts = new LinearLayout(AppPickerActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(pp, 0, 0, 0);
                texts.addView(Ui.text(AppPickerActivity.this, it.label, 16, Ui.TEXT, false));
                if (it.suggested) texts.addView(Ui.text(AppPickerActivity.this, "음악·영상 앱", 12, Ui.ACCENT, true));
                r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                CheckBox cb = new CheckBox(AppPickerActivity.this);
                cb.setChecked(selected.contains(it.pkg));
                cb.setClickable(false);
                r.addView(cb);
                r.setOnClickListener(v -> {
                    if (selected.contains(it.pkg)) selected.remove(it.pkg);
                    else selected.add(it.pkg);
                    cb.setChecked(selected.contains(it.pkg));
                    save();
                });
                LinearLayout w = new LinearLayout(AppPickerActivity.this);
                w.setPadding(0, 0, 0, Ui.dp(AppPickerActivity.this, 8));
                w.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                return w;
            }
        };
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        android.widget.Button done = Ui.button(this, "완료", true);
        ((LinearLayout.LayoutParams) done.getLayoutParams()).bottomMargin = Ui.dp(this, 12);
        ((LinearLayout.LayoutParams) done.getLayoutParams()).topMargin = Ui.dp(this, 4);
        done.setOnClickListener(v -> finish());
        root.addView(done);
        frame.addView(root);
        setContentView(frame);

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        new Thread(this::load).start();
    }

    private void load() {
        PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String, Item> byPkg = new HashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(launcher, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || byPkg.containsKey(pkg)) continue;
            Item it = new Item();
            it.pkg = pkg;
            ApplicationInfo ai = ri.activityInfo.applicationInfo;
            it.label = pm.getApplicationLabel(ai).toString();
            it.icon = pm.getApplicationIcon(ai);
            it.suggested = Prefs.SUGGESTED.contains(pkg);
            byPkg.put(pkg, it);
        }
        List<Item> items = new ArrayList<>(byPkg.values());
        Collator col = Collator.getInstance(Locale.KOREAN);
        items.sort((a, b) -> {
            boolean sa = selected.contains(a.pkg) || a.suggested;
            boolean sb = selected.contains(b.pkg) || b.suggested;
            if (sa != sb) return sa ? -1 : 1;
            return col.compare(a.label, b.label);
        });
        runOnUiThread(() -> {
            all.clear();
            all.addAll(items);
            filter("");
        });
    }

    private void filter(String q) {
        shown.clear();
        String s = q.trim().toLowerCase(Locale.ROOT);
        for (Item it : all) {
            if (s.isEmpty() || it.label.toLowerCase(Locale.ROOT).contains(s) || it.pkg.contains(s)) shown.add(it);
        }
        adapter.notifyDataSetChanged();
    }

    private void save() {
        List<String> keep = new ArrayList<>();
        for (String p : prefs.targets()) if (selected.contains(p)) keep.add(p);
        for (String p : selected) if (!keep.contains(p)) keep.add(p);
        prefs.setTargets(keep);
        if (prefs.enabled()) RouterService.refresh(this);
    }
}
