package ru.oneme.mirror;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Vibrator;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

/** Built-in QR scanner: Camera2 preview + ZXing decoding on the luma plane. */
public final class ScanActivity extends Activity {

    private static final int REQ_CAMERA = 1;

    private TextureView preview;
    private HandlerThread bgThread;
    private Handler bgHandler;
    private CameraDevice camera;
    private ImageReader reader;
    private volatile boolean decoded;
    private long lastDecodeMs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        preview = new TextureView(this);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(preview, new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        TextView hint = new TextView(this);
        hint.setText("Наведите камеру на QR-код на телефоне-приёмнике");
        hint.setTextSize(18);
        hint.setTextColor(Ui.TX);
        hint.setBackground(Ui.darkGlass(this));
        hint.setPadding(48, 32, 48, 32);
        android.widget.FrameLayout.LayoutParams hp = new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL;
        root.addView(hint, hp);
        setContentView(root);

        // Listener is installed unconditionally; openCamera() re-checks the permission.
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) { openCamera(st); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQ_CAMERA) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            recreate();
        } else {
            Toast.makeText(this, "Без доступа к камере QR можно ввести вручную",
                    Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void openCamera(SurfaceTexture surfaceTexture) {
        try {
            CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            String cameraId = null;
            Size size = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id;
                    StreamConfigurationMap map = cc.get(
                            CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    if (map != null) size = pickSize(map.getOutputSizes(ImageFormat.YUV_420_888));
                    break;
                }
            }
            if (cameraId == null || size == null) {
                Toast.makeText(this, "Камера не найдена", Toast.LENGTH_LONG).show();
                finish();
                return;
            }

            bgThread = new HandlerThread("qr-scan");
            bgThread.start();
            bgHandler = new Handler(bgThread.getLooper());

            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(),
                    ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(r -> {
                Image img = r.acquireLatestImage();
                if (img == null) return;
                try {
                    maybeDecode(img);
                } finally {
                    img.close();
                }
            }, bgHandler);

            surfaceTexture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            Surface previewSurface = new Surface(surfaceTexture);

            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
            cm.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice device) {
                    camera = device;
                    try {
                        CaptureRequest.Builder b = device.createCaptureRequest(
                                CameraDevice.TEMPLATE_PREVIEW);
                        // Without continuous AF many phones stay focused at infinity
                        // and a QR on a nearby screen is a blur ZXing cannot read.
                        b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                        b.set(CaptureRequest.CONTROL_AF_MODE,
                                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        b.set(CaptureRequest.CONTROL_AE_MODE,
                                CaptureRequest.CONTROL_AE_MODE_ON);
                        b.addTarget(previewSurface);
                        b.addTarget(reader.getSurface());
                        device.createCaptureSession(
                                Arrays.asList(previewSurface, reader.getSurface()),
                                new CameraCaptureSession.StateCallback() {
                                    @Override public void onConfigured(CameraCaptureSession s) {
                                        try {
                                            s.setRepeatingRequest(b.build(), null, bgHandler);
                                        } catch (Exception e) {
                                            finish();
                                        }
                                    }
                                    @Override public void onConfigureFailed(CameraCaptureSession s) {
                                        finish();
                                    }
                                }, bgHandler);
                    } catch (Exception e) {
                        finish();
                    }
                }
                @Override public void onDisconnected(CameraDevice device) { device.close(); }
                @Override public void onError(CameraDevice device, int error) {
                    device.close();
                    finish();
                }
            }, bgHandler);
        } catch (CameraAccessException e) {
            Toast.makeText(this, "Камера недоступна", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private Size pickSize(Size[] sizes) {
        if (sizes == null || sizes.length == 0) return null;
        Size best = null;
        long bestAreaDiff = Long.MAX_VALUE;
        for (Size s : sizes) {
            if (s.getWidth() < 640) continue;
            long diff = Math.abs((long) s.getWidth() * s.getHeight() - 1280L * 720L);
            if (diff < bestAreaDiff) {
                bestAreaDiff = diff;
                best = s;
            }
        }
        return best != null ? best : sizes[0];
    }

    private void maybeDecode(Image img) {
        if (decoded) return;
        long now = System.currentTimeMillis();
        if (now - lastDecodeMs < 250) return;
        lastDecodeMs = now;
        String text = null;
        try {
            text = decodeFrame(img);
        } catch (Exception ignored) {
            // frame without a readable QR code — keep scanning
        }
        if (text != null && !text.isEmpty()) {
            decoded = true;
            final String result = text;
            runOnUiThread(() -> {
                Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null) v.vibrate(80);
                getIntent().putExtra("SCAN_RESULT", result);
                setResult(RESULT_OK, getIntent());
                finish();
            });
        }
    }

    private String decodeFrame(Image img) {
        Image.Plane yPlane = img.getPlanes()[0];
        int w = img.getWidth(), h = img.getHeight();
        int stride = yPlane.getRowStride(), pixelStride = yPlane.getPixelStride();
        // ImageReader buffers are direct/native: buf.array() throws
        // UnsupportedOperationException, which the old code swallowed per frame,
        // so not a single QR was ever decoded. Copy via absolute gets instead.
        ByteBuffer buf = yPlane.getBuffer().duplicate();
        byte[] packed = new byte[w * h];
        if (pixelStride == 1 && stride == w) {
            buf.position(0);
            buf.get(packed);
        } else if (pixelStride == 1) {
            byte[] rowBytes = new byte[w];
            for (int y = 0; y < h; y++) {
                buf.position(y * stride);
                buf.get(rowBytes);
                System.arraycopy(rowBytes, 0, packed, y * w, w);
            }
        } else {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    packed[y * w + x] = buf.get(y * stride + x * pixelStride);
                }
            }
        }

        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS,
                EnumSet.of(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE);

        // Sensor frames are landscape while the phone is held portrait, so the
        // QR arrives rotated 90/270 degrees; try every rotation and both
        // binarizers (Hybrid fails on screen glare / uneven brightness).
        QRCodeReader reader = new QRCodeReader();
        for (int rotation = 0; rotation < 4; rotation++) {
            LuminanceSource src = rotatedSource(packed, w, h, rotation);
            for (boolean global : new boolean[]{false, true}) {
                try {
                    BinaryBitmap bmp = new BinaryBitmap(global
                            ? new GlobalHistogramBinarizer(src)
                            : new HybridBinarizer(src));
                    String text = reader.decode(bmp, hints).getText();
                    if (text != null && !text.isEmpty()) return text;
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private LuminanceSource rotatedSource(byte[] src, int w, int h, int rotation) {
        if (rotation == 0) {
            return matrixSource(src, w, h);
        }
        boolean swap = rotation % 2 == 1;
        int nw = swap ? h : w, nh = swap ? w : h;
        byte[] dst = new byte[src.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int nx, ny;
                switch (rotation) {
                    case 1:  nx = h - 1 - y; ny = x; break;              // 90 CW
                    case 2:  nx = w - 1 - x; ny = h - 1 - y; break;      // 180
                    default: nx = y;         ny = w - 1 - x; break;      // 270 CW
                }
                dst[ny * nw + nx] = src[y * w + x];
            }
        }
        return matrixSource(dst, nw, nh);
    }

    private LuminanceSource matrixSource(byte[] matrix, int w, int h) {
        return new LuminanceSource(w, h) {
            @Override public byte[] getRow(int y, byte[] row) {
                if (row == null || row.length < w) row = new byte[w];
                System.arraycopy(matrix, y * w, row, 0, w);
                return row;
            }
            @Override public byte[] getMatrix() { return matrix; }
        };
    }

    @Override
    protected void onDestroy() {
        if (camera != null) camera.close();
        if (reader != null) reader.close();
        if (bgThread != null) bgThread.quitSafely();
        super.onDestroy();
    }
}
