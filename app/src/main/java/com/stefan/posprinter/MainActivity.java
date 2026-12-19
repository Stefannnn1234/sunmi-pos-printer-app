package com.stefan.posprinter;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.RemoteException;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;

import woyou.aidlservice.jiuiv5.ICallback;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final int REQ_CAMERA_PERMISSION = 100;
    private static final int REQ_TAKE_PHOTO = 200;
    private static final int REQ_PICK_PHOTO = 201;

    private TextView statusText;
    private ImageView imagePreview;
    private Button btnPrintPhoto;

    private Bitmap currentBitmap;
    private Uri pendingCameraUri;

    private final ICallback printCallback = new ICallback.Stub() {
        @Override
        public void onRunResult(boolean isSuccess) {
            runOnUiThread(() -> Toast.makeText(MainActivity.this,
                    isSuccess ? "Printed" : "Print failed", Toast.LENGTH_SHORT).show());
        }

        @Override
        public void onReturnString(String result) {
            Log.d(TAG, "onReturnString: " + result);
        }

        @Override
        public void onRaiseException(int code, String msg) {
            runOnUiThread(() -> Toast.makeText(MainActivity.this,
                    "Printer error " + code + ": " + msg, Toast.LENGTH_LONG).show());
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        statusText = findViewById(R.id.statusText);
        imagePreview = findViewById(R.id.imagePreview);
        btnPrintPhoto = findViewById(R.id.btnPrintPhoto);

        findViewById(R.id.btnTakePhoto).setOnClickListener(v -> onTakePhotoClicked());
        findViewById(R.id.btnPickPhoto).setOnClickListener(v -> onPickPhotoClicked());
        btnPrintPhoto.setOnClickListener(v -> onPrintPhotoClicked());
        findViewById(R.id.btnPrintLabel).setOnClickListener(v -> onPrintLabelClicked());

        PrinterHelper.getInstance().connect(this, new PrinterHelper.ConnectionListener() {
            @Override
            public void onConnected() {
                runOnUiThread(() -> statusText.setText("Printer connected"));
            }

            @Override
            public void onDisconnected() {
                runOnUiThread(() -> statusText.setText("Printer disconnected"));
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        PrinterHelper.getInstance().disconnect();
    }

    // ---------- Photo capture / pick ----------

    private void onTakePhotoClicked() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.CAMERA}, REQ_CAMERA_PERMISSION);
            return;
        }
        launchCamera();
    }

    private void launchCamera() {
        try {
            File photoFile = File.createTempFile("capture_", ".jpg", getCacheDir());
            pendingCameraUri = FileProvider.getUriForFile(
                    this, "com.stefan.posprinter.fileprovider", photoFile);
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, pendingCameraUri);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(intent, REQ_TAKE_PHOTO);
        } catch (IOException e) {
            Toast.makeText(this, "Could not start camera: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA_PERMISSION
                && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            launchCamera();
        } else if (requestCode == REQ_CAMERA_PERMISSION) {
            Toast.makeText(this, "Camera permission is needed to take a photo", Toast.LENGTH_SHORT).show();
        }
    }

    private void onPickPhotoClicked() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        startActivityForResult(Intent.createChooser(intent, "Select photo"), REQ_PICK_PHOTO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK) return;

        try {
            Bitmap bitmap = null;
            if (requestCode == REQ_TAKE_PHOTO && pendingCameraUri != null) {
                bitmap = decodeSampledBitmap(pendingCameraUri);
            } else if (requestCode == REQ_PICK_PHOTO && data != null && data.getData() != null) {
                bitmap = decodeSampledBitmap(data.getData());
            }
            if (bitmap != null) {
                currentBitmap = bitmap;
                imagePreview.setImageBitmap(bitmap);
                btnPrintPhoto.setEnabled(true);
            }
        } catch (IOException e) {
            Toast.makeText(this, "Could not load photo: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** Decodes a Uri to a Bitmap, downsampling large camera photos to avoid out-of-memory. */
    private Bitmap decodeSampledBitmap(Uri uri) throws IOException {
        int targetMaxDimension = 1600;
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            android.graphics.BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        while ((bounds.outWidth / sample) > targetMaxDimension || (bounds.outHeight / sample) > targetMaxDimension) {
            sample *= 2;
        }
        android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
        opts.inSampleSize = sample;
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            return android.graphics.BitmapFactory.decodeStream(in, null, opts);
        }
    }

    // ---------- Printing ----------

    private void onPrintPhotoClicked() {
        if (currentBitmap == null) return;
        if (!PrinterHelper.getInstance().isConnected()) {
            Toast.makeText(this, "Printer not connected yet", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            PrinterHelper.getInstance().printPhoto(currentBitmap, printCallback);
        } catch (RemoteException e) {
            Toast.makeText(this, "Print failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void onPrintLabelClicked() {
        if (!PrinterHelper.getInstance().isConnected()) {
            Toast.makeText(this, "Printer not connected yet", Toast.LENGTH_SHORT).show();
            return;
        }
        EditText titleField = findViewById(R.id.labelTitle);
        EditText subtitleField = findViewById(R.id.labelSubtitle);
        EditText barcodeField = findViewById(R.id.labelBarcode);

        String title = titleField.getText().toString();
        String subtitle = subtitleField.getText().toString();
        String barcode = barcodeField.getText().toString();

        if (title.trim().isEmpty() && subtitle.trim().isEmpty() && barcode.trim().isEmpty()) {
            Toast.makeText(this, "Enter at least a title", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            PrinterHelper.getInstance().printLabel(title, subtitle, barcode, printCallback);
        } catch (RemoteException e) {
            Toast.makeText(this, "Print failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
