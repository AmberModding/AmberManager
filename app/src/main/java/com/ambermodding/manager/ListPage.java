package com.ambermodding.manager;

import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** A page with a header, a list of mods and a text for when it is empty. */
abstract class ListPage<T> extends MainActivity.Page {
    static final class Row {
        final View root;
        final ImageView icon;
        final TextView name, info, description;
        final Switch toggle;
        final Button action;

        Row(View root) {
            this.root = root;
            icon = root.findViewById(R.id.icon);
            name = root.findViewById(R.id.name);
            info = root.findViewById(R.id.info);
            description = root.findViewById(R.id.description);
            toggle = root.findViewById(R.id.toggle);
            action = root.findViewById(R.id.action);
        }
    }

    TextView title, subtitle, emptyText;
    ImageButton extra, refresh;
    EditText search;
    Button emptyAction, all;
    private View empty;
    private GridView list;
    private int scroll;
    private List<T> items = new ArrayList<>();

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return items.size(); }

        @Override public Object getItem(int i) { return items.get(i); }

        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View old, ViewGroup parent) {
            if (old == null) {
                old = app.getLayoutInflater().inflate(R.layout.row_mod, parent, false);
                old.setTag(new Row(old));
            }
            fill((Row) old.getTag(), items.get(i));
            return old;
        }
    };

    ListPage(MainActivity app) { super(app); }

    @Override int layout() { return R.layout.page_list; }

    @Override void bind(View root) {
        if (list != null) scroll = list.getFirstVisiblePosition();
        title = root.findViewById(R.id.list_title);
        subtitle = root.findViewById(R.id.list_subtitle);
        extra = root.findViewById(R.id.extra);
        refresh = root.findViewById(R.id.list_refresh);
        search = root.findViewById(R.id.search);
        all = root.findViewById(R.id.all);
        empty = root.findViewById(R.id.empty);
        emptyText = root.findViewById(R.id.empty_text);
        emptyAction = root.findViewById(R.id.empty_action);
        list = root.findViewById(R.id.list);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> open(items.get(i)));
        list.setSelection(scroll);
    }

    /** `none` is shown if there are no items. */
    void show(List<T> now, String none) {
        items = now;
        adapter.notifyDataSetChanged();
        empty.setVisibility(now.isEmpty() ? View.VISIBLE : View.GONE);
        emptyText.setText(none);
    }

    abstract void fill(Row row, T item);

    abstract void open(T item);
}
