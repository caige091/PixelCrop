package com.xjl.pixelcrop;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.xjl.pixelcrop.Ui.*;

public final class MainActivity extends Activity {
    private static final int PICK = 1, WRITE = 2;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    Ui ui;
    private FrameLayout root;
    private View blocker;
    private Editor editor;
    private Uri opened, saved;
    private boolean preview, busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        root = new FrameLayout(this);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            getWindow().setNavigationBarContrastEnforced(false);
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        render();
        Uri uri = null;
        Rect bounds = null;
        if (state != null) {
            uri = state.getParcelable("opened");
            bounds = state.getParcelable("selection");
        } else {
            Intent input = getIntent();
            if (Intent.ACTION_SEND.equals(input.getAction())) {
                Object stream = input.getParcelableExtra(Intent.EXTRA_STREAM);
                if (stream instanceof Uri) uri = (Uri)stream;
            } else if (Intent.ACTION_VIEW.equals(input.getAction())) uri = input.getData();
        }
        if (uri != null) load(uri, bounds);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (editor != null) {
            state.putParcelable("opened", opened);
            state.putParcelable("selection", editor.rect());
        }
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        render();
    }

    private void render() {
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        root.removeAllViews();
        root.setBackgroundColor(editor == null ? PAGE : Color.WHITE);
        LinearLayout page = ui.line(true);
        root.addView(page, MATCH_PARENT, MATCH_PARENT);
        page.addView(header(), ui.box(MATCH_PARENT, wide ? 52 : 64));
        View body = editor == null ? home(wide) : preview ? previewPage() : editor.build(wide);
        page.addView(body, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        if (busy) root.addView(blocker, MATCH_PARENT, MATCH_PARENT);
    }

    private View header() {
        LinearLayout bar = ui.line(false);
        bar.setPadding(ui.dp(15),0,ui.dp(14),0);
        if (preview) {
            bar.addView(ui.tool(R.drawable.ic_left, "返回编辑", INK, 0, v -> back()), ui.box(44,44));
            ui.gap(bar, 4);
        } else {
            ImageView logo = new ImageView(this);
            logo.setBackground(ui.shape(ACCENT, 10));
            logo.setImageResource(R.drawable.ic_foreground);
            logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            bar.addView(logo, ui.box(32,32));
            ui.gap(bar, 9);
        }
        String title = preview ? (saved == null ? "裁剪预览" : "已保存到相册") : getString(R.string.app_name);
        TextView heading = ui.text(title, 19, INK, true);
        heading.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        heading.setSingleLine();
        heading.setAutoSizeTextTypeUniformWithConfiguration(13, 19, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        bar.addView(heading, ui.fill(44));
        if (editor != null) {
            if (!preview) {
                bar.addView(ui.button("换图",R.drawable.ic_photo,INK,0,v -> pick()),ui.box(WRAP_CONTENT,44));
                ui.gap(bar,2);
            }
            boolean share = preview && saved != null;
            TextView action = ui.button(share ? "分享" : "保存", share ? R.drawable.ic_share : R.drawable.ic_save,
                    Color.WHITE, ACCENT, v -> { if (share) share(); else save(); });
            bar.addView(action, ui.box(WRAP_CONTENT,42));
        }
        return bar;
    }

    private View home(boolean wide) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout panel = ui.line(true);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(ui.dp(16),ui.dp(12),ui.dp(16),ui.dp(wide ? 16 : 68));
        ImageView art = new ImageView(this);
        art.setImageResource(R.drawable.intro);
        panel.addView(art, ui.box(wide ? 160 : 260, wide ? 90 : 180));
        ui.gap(panel,wide ? 6 : 24);
        panel.addView(ui.text("自由裁到 1 像素",26, INK,true));
        ui.gap(panel,12);
        panel.addView(ui.text("四边独立调整，表格可按行裁剪",15, MUTED,false));
        ui.gap(panel,wide ? 16 : 34);
        TextView choose = ui.button("选择图片", R.drawable.ic_photo, Color.WHITE, ACCENT, v -> pick());
        choose.setTextSize(17);
        choose.setGravity(Gravity.CENTER);
        ui.labelIcon(choose, R.drawable.ic_photo, Color.WHITE, 22, false);
        choose.setPadding(ui.dp(50),0,ui.dp(50),0);
        choose.setBackground(ui.touch(ACCENT, 18));
        panel.addView(choose,ui.box(WRAP_CONTENT,56));
        ui.gap(panel,18);
        panel.addView(ui.text("也可以从相册分享图片到这里",13,MUTED,false));
        scroll.addView(panel);
        return scroll;
    }

    void showPreview() {
        preview = true;
        saved = null;
        render();
    }

    private View previewPage() {
        LinearLayout panel = ui.line(true);
        panel.setBackgroundColor(DARK);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.addView(new CropCanvas(this, editor.source, editor.crop, null),
                new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        String dimensions = editor.crop.width() + " × " + editor.crop.height() + " px";
        panel.addView(ui.text(dimensions, 19, Color.WHITE, true), ui.box(MATCH_PARENT,36));
        String caption = saved == null ? "双指放大查看细节，保存为 PNG 副本" : "已另存 PNG 副本至「像素裁剪」相册";
        panel.addView(ui.text(caption, 14, FAINT, false), ui.box(MATCH_PARENT,30));
        ui.gap(panel, 12);
        LinearLayout options = ui.line(false);
        options.setGravity(Gravity.CENTER);
        options.addView(ui.button("继续编辑", R.drawable.ic_edit, Color.WHITE, SURFACE, v -> back()),
                ui.box(WRAP_CONTENT,46));
        if (saved != null) {
            ui.gap(options, 14);
            options.addView(ui.button("选择新图片", R.drawable.ic_photo, Color.WHITE, ACCENT, v -> pick()),
                    ui.box(WRAP_CONTENT,46));
        }
        panel.addView(options);
        ui.gap(panel, 24);
        return panel;
    }

    private void pick() {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        Intent picker = Build.VERSION.SDK_INT >= 33
                ? new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*") : open;
        try {
            startActivityForResult(picker, PICK);
        } catch (ActivityNotFoundException unavailable) {
            try { startActivityForResult(open, PICK); }
            catch (ActivityNotFoundException e) { message("请从相册分享图片到像素裁剪"); }
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent input) {
        super.onActivityResult(request,result,input);
        if (request == PICK && result == RESULT_OK && input != null && input.getData() != null)
            load(input.getData(),null);
    }

    private void load(Uri uri, Rect restore) {
        if (!"content".equals(uri.getScheme())) { message("请从相册选择一张图片"); return; }
        if (busy) return;
        startBusy("正在打开图片…");
        worker.execute(() -> {
            try {
                ImageStore.Source source = ImageStore.open(getApplicationContext(), uri);
                List<Rect> rows = findRows(source);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) { source.close(); return; }
                    if (editor != null) {
                        ImageStore.Source old = editor.source;
                        worker.execute(old::close);
                    }
                    editor = new Editor(this, source, rows);
                    editor.restore(restore);
                    opened = uri;
                    preview = false;
                    saved = null;
                    stopBusy();
                    render();
                });
            } catch (IOException e) {
                failed(e);
            }
        });
    }

    private List<Rect> findRows(ImageStore.Source source) {
        Bitmap b = source.preview;
        int w = b.getWidth(), h = b.getHeight();
        try {
            int[] pixels = new int[w*h];
            b.getPixels(pixels,0,w,0,0,w,h);
            List<Rect> result = new ArrayList<>();
            for (RowDetector.Row row : RowDetector.detect(pixels,w,h)) {
                int top = (int) ((long)row.top * source.height / h);
                int bottom = (int) (((long)row.bottom * source.height + h-1) / h);
                result.add(new Rect(0,top,source.width,bottom));
            }
            return result;
        } catch (OutOfMemoryError lowMemory) {
            return Collections.emptyList();
        }
    }

    private void save() {
        if (busy || editor == null) return;
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, WRITE);
            return;
        }
        startBusy("正在保存 PNG 副本…");
        Rect area = editor.rect();
        ImageStore.Source source = editor.source;
        worker.execute(() -> {
            try {
                Uri uri = source.save(getApplicationContext(), area);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    stopBusy();
                    saved = uri;
                    preview = true;
                    render();
                });
            } catch (IOException e) {
                failed(e);
            }
        });
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] names, int[] grants) {
        super.onRequestPermissionsResult(requestCode,names,grants);
        if (requestCode != WRITE) return;
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) save();
        else message("需要存储权限才能将裁剪副本保存到相册");
    }

    private void share() {
        Intent send = new Intent(Intent.ACTION_SEND).setType("image/png");
        send.putExtra(Intent.EXTRA_STREAM, saved);
        send.setClipData(ClipData.newUri(getContentResolver(), "裁剪图片", saved));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "分享裁剪图片"));
    }

    private void startBusy(String text) {
        busy = true;
        LinearLayout cover = ui.line(true);
        cover.setGravity(Gravity.CENTER);
        cover.setBackgroundColor(0xd9f6f7fc);
        cover.setClickable(true);
        cover.addView(new ProgressBar(this),ui.box(38,38));
        ui.gap(cover,16);
        cover.addView(ui.text(text,15,INK,true));
        blocker = cover;
        root.addView(cover, MATCH_PARENT, MATCH_PARENT);
    }

    private void stopBusy() {
        busy = false;
        root.removeView(blocker);
        blocker = null;
    }

    private void failed(IOException error) {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            stopBusy();
            message(error.getMessage() == null ? "处理失败，请换一张图片重试" : error.getMessage());
        });
    }

    private void message(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }

    @Override public void onBackPressed() { back(); }

    private void back() {
        if (busy) return;
        if (!preview) { finish(); return; }
        preview = false;
        render();
    }

    @Override protected void onDestroy() {
        if (editor != null) worker.execute(editor.source::close);
        worker.shutdown();
        super.onDestroy();
    }
}
