package cool.ibukifuuko.nagisafetch;

import android.app.Dialog;
import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/** Main thread only. GL and Vulkan may arrive in either order. */
final class GraphicsDetails {
    VulkanStats stats;
    GpuInfo gl;
    private Dialog dialog;
    private TextView detail;

    void clear() {
        if (dialog != null) dialog.dismiss();
        dialog = null; detail = null; stats = null; gl = null;
    }
    private void open(MaterialAlertDialogBuilder builder, View content) {
        dialog = builder.setView(content).setPositiveButton("关闭", null)
                .setOnDismissListener(d -> { if (dialog == d) { dialog = null; detail = null; } }).show();
    }
    void refresh() {
        if (detail == null || stats == null) return;
        String release = gl == null ? "" : stats.mali(gl.vendor, gl.renderer, gl.version);
        detail.setText("GPU · Vulkan\n" + stats.device + "\n\nVulkan API\n" + stats.api
                + "\n\n驱动原值（无符号）\n" + stats.driver + " · " + stats.hex()
                + (release.isEmpty() ? "" : "\n\nMali 驱动\n" + release)
                + "\n\nGPU · OpenGL ES\n" + (gl == null ? "读取中…" : gl.vendor + " · " + gl.renderer)
                + "\n\nGL_VERSION\n" + (gl == null ? "读取中…" : gl.version));
    }
    void driver(Context context) {
        if (dialog != null || stats == null || Live.NA.equals(stats.driver)) return;
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(context).setTitle("驱动详情");
        Context c = b.getContext();
        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        detail = new TextView(c);
        int pad = Math.round(24 * c.getResources().getDisplayMetrics().density);
        detail.setPadding(pad,pad/2,pad,0);
        detail.setTextIsSelectable(true);
        scroll.addView(detail);
        refresh(); open(b, scroll);
    }
    void extensions(Context context) {
        VulkanStats snapshot = stats;
        if (dialog != null || snapshot == null || snapshot.entries == null) return;
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(context).setTitle("Vulkan 设备扩展");
        Context c = b.getContext();
        int pad = Math.round(24 * c.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad,pad/2,pad,0);
        TextInputLayout field = new TextInputLayout(c);
        field.setHint("搜索扩展名或 specVersion");
        TextInputEditText input = new TextInputEditText(c);
        input.setSingleLine(true);
        field.addView(input); box.addView(field);
        TextView count = new TextView(c); count.setPadding(0,pad/2,0,pad/4); box.addView(count);
        ListView list = new ListView(c);
        box.addView(list,new LinearLayout.LayoutParams(-1,Math.min(pad*15,c.getResources().getDisplayMetrics().heightPixels/2),1));
        ArrayAdapter<String> rows = new ArrayAdapter<String>(c,android.R.layout.simple_list_item_1) {
            @Override public View getView(int position, View recycled, android.view.ViewGroup parent) {
                TextView row = recycled == null ? new TextView(c) : (TextView) recycled;
                row.setTextSize(14); row.setPadding(0,pad/2,0,pad/2);
                row.setText(getItem(position));
                return row;
            }
        };
        list.setAdapter(rows);
        TextWatcher filter = new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int n,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int n) {}
            public void afterTextChanged(Editable s) {
                rows.clear(); rows.addAll(snapshot.search(s.toString())); list.setSelection(0);
                count.setText((rows.isEmpty() ? "无结果 · " : "") + rows.getCount() + " / " + snapshot.entries.length);
            }
        };
        input.addTextChangedListener(filter); filter.afterTextChanged(input.getText());
        open(b,box);
    }
}
