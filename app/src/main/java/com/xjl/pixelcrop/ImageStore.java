package com.xjl.pixelcrop;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.exifinterface.media.ExifInterface;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/** Blocking image operations. All public coordinates refer to the upright, full-size image. */
final class ImageStore {
    private static final String ALBUM = "像素裁剪";
    private static final int MAX_PREVIEW_EDGE = 4096;
    private static final long MAX_PREVIEW_PIXELS = 4_194_304L;

    private ImageStore() {}

    static Source open(Context context, Uri uri) throws IOException {
        // A picker or share provider may expose a non-seekable, single-use stream.
        File file = File.createTempFile("pixelcrop-", ".img", context.getCacheDir());
        boolean retained = false;
        try {
            try (InputStream in = context.getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(file)) {
                if (in == null) throw new IOException("无法读取这张图片");
                byte[] bytes = new byte[65536];
                int n;
                while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
            }

            String path = file.getAbsolutePath();
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            int w = opts.outWidth, h = opts.outHeight;
            if (w <= 0 || h <= 0) throw new IOException("图片已损坏或格式不受支持");

            Matrix orientation = readOrientation(file);
            RectF bounds = new RectF(0, 0, w, h);
            orientation.mapRect(bounds);
            // Translate the rotated or mirrored rectangle to the preview's upper-left origin.
            Matrix toRaw = new Matrix(orientation);
            toRaw.postTranslate(-bounds.left, -bounds.top);
            if (!toRaw.invert(toRaw)) throw new IOException("无法读取图片方向");

            int sample = 1;
            while (w / sample > MAX_PREVIEW_EDGE || h / sample > MAX_PREVIEW_EDGE
                    || (long) w * h / sample / sample > MAX_PREVIEW_PIXELS) {
                sample *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inScaled = false;
            opts.inSampleSize = sample;
            Bitmap raw = BitmapFactory.decodeFile(path, opts);
            if (raw == null) throw new IOException("无法解码这张图片");
            Bitmap preview = transform(raw, new Rect(0, 0, raw.getWidth(), raw.getHeight()), orientation);
            int width = Math.round(bounds.width()), height = Math.round(bounds.height());
            boolean exact = preview.getWidth() == width && preview.getHeight() == height;
            Source source = new Source(width, height, preview, exact ? null : file, orientation, toRaw);
            retained = !exact;
            return source;
        } catch (OutOfMemoryError e) {
            throw new IOException("内存不足，无法打开这张图片", e);
        } catch (RuntimeException e) {
            throw new IOException("无法读取图片，请重新选择", e);
        } finally {
            if (!retained) file.delete();
        }
    }

    private static Matrix readOrientation(File file) {
        Matrix matrix = new Matrix();
        try {
            ExifInterface exif = new ExifInterface(file);
            if (exif.isFlipped()) matrix.setScale(-1, 1);
            matrix.postRotate(exif.getRotationDegrees());
        } catch (IOException ignored) {
            // Some formats BitmapFactory can decode have no readable EXIF block.
        }
        return matrix;
    }

    /** Takes ownership of the temporary decoded bitmap. Never pass a displayed preview here. */
    private static Bitmap transform(Bitmap raw, Rect area, Matrix orientation) {
        Bitmap result = null;
        try {
            result = Bitmap.createBitmap(raw, area.left, area.top, area.width(), area.height(),
                    orientation, false);
            return result;
        } finally {
            if (result != raw) raw.recycle();
        }
    }

    static final class Source implements Closeable {
        final int width;
        final int height;
        final Bitmap preview;
        private final File original;
        private final Matrix orientation;
        private final Matrix toRaw;
        private boolean closed;

        private Source(int width, int height, Bitmap preview, File original,
                       Matrix orientation, Matrix toRaw) {
            this.width = width;
            this.height = height;
            this.preview = preview;
            this.original = original;
            this.orientation = orientation;
            this.toRaw = toRaw;
        }

        synchronized Uri save(Context context, Rect crop) throws IOException {
            if (closed) throw new IOException("请重新打开图片");
            Rect area = new Rect(crop);
            if (area.isEmpty() || area.left < 0 || area.top < 0
                    || area.right > width || area.bottom > height) {
                throw new IOException("裁剪范围超出图片边界");
            }
            Bitmap result = null;
            try {
                result = decodeCrop(area);
                if (result.getWidth() != area.width() || result.getHeight() != area.height()) {
                    throw new IOException("无法按原始尺寸裁剪这张图片");
                }
                return writePng(context.getContentResolver(), result);
            } catch (OutOfMemoryError e) {
                throw new IOException("内存不足，请缩小裁剪范围后重试", e);
            } catch (RuntimeException e) {
                throw new IOException("保存失败，请检查相册权限和存储空间", e);
            } finally {
                if (result != null && result != preview) result.recycle();
            }
        }

        @SuppressWarnings("deprecation") // The two-argument overload works on API 26–30 too.
        private Bitmap decodeCrop(Rect area) throws IOException {
            if (original == null) {
                return Bitmap.createBitmap(preview, area.left, area.top, area.width(), area.height());
            }

            // Never rescale a thumbnail for export. Decode just the selected source pixels.
            RectF mapped = new RectF(area);
            toRaw.mapRect(mapped);
            Rect rawArea = new Rect();
            mapped.round(rawArea);
            String path = original.getAbsolutePath();
            BitmapRegionDecoder decoder = null;
            Bitmap region = null;
            try {
                decoder = BitmapRegionDecoder.newInstance(path, false);
                if (decoder != null) region = decoder.decodeRegion(rawArea, null);
            } catch (IOException ignored) {
                // Region decoding supports fewer formats than BitmapFactory.
            } finally {
                if (decoder != null) decoder.recycle();
            }
            if (region != null) {
                return transform(region, new Rect(0, 0, region.getWidth(), region.getHeight()), orientation);
            }

            if ((long) width * height > Runtime.getRuntime().maxMemory() / 8) {
                throw new IOException("这张图片过大，且此格式不支持局部解码");
            }
            Bitmap full = BitmapFactory.decodeFile(path);
            if (full == null) throw new IOException("无法读取原图，请重新选择");
            return transform(full, rawArea, orientation);
        }

        @Override public synchronized void close() {
            if (closed) return;
            closed = true;
            if (original != null) original.delete();
            // The view may still be rendering the preview. Leave its lifetime to the UI and GC.
        }
    }

    @SuppressWarnings("deprecation")
    private static Uri writePng(ContentResolver resolver, Bitmap image) throws IOException {
        long now = System.currentTimeMillis();
        String name = "PixelCrop_" + now + "_" + UUID.randomUUID().toString().substring(0, 6) + ".png";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.DATE_TAKEN, now);
        values.put(MediaStore.Images.Media.WIDTH, image.getWidth());
        values.put(MediaStore.Images.Media.HEIGHT, image.getHeight());
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM);
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        } else {
            File pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
            File dir = new File(pictures, ALBUM);
            if (!dir.mkdirs() && !dir.isDirectory()) throw new IOException("无法创建相册目录");
            values.put(MediaStore.Images.Media.DATA, new File(dir, name).getAbsolutePath());
        }
        Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("无法在相册中创建图片");
        boolean complete = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri, "w")) {
                if (out == null || !image.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw new IOException("写入图片失败，请检查存储空间");
                }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING, 0);
                if (resolver.update(uri, values, null, null) != 1) {
                    throw new IOException("无法将图片发布到相册");
                }
            }
            complete = true;
            return uri;
        } finally {
            if (!complete) {
                try {
                    resolver.delete(uri, null, null);
                } catch (RuntimeException ignored) {
                    // Preserve the original write failure.
                }
            }
        }
    }
}
