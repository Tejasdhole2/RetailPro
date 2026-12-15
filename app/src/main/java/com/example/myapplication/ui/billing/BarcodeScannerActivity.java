package com.example.myapplication.ui.billing;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AlertDialog;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import com.example.myapplication.databinding.ActivityBarcodeScannerBinding;
import com.example.myapplication.ui.BaseActivity;
import com.google.android.material.textfield.TextInputEditText;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BarcodeScannerActivity extends BaseActivity {
    public static final String EXTRA_BARCODE = "scanned_barcode";

    private ActivityBarcodeScannerBinding binding;
    private ExecutorService cameraExecutor;
    private BarcodeScanner barcodeScanner;
    private volatile boolean resultDelivered = false;
    private long lastScanTimestamp = 0L;
    private String lastScanValue = "";
    private androidx.camera.core.Camera boundCamera;
    private boolean torchOn = false;

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCamera();
                } else {
                    binding.tvScanStatus.setText("Camera permission denied. You can still enter the barcode manually below.");
                    Toast.makeText(this, "Camera permission is needed for scanning. Use manual entry.", Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityBarcodeScannerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        cameraExecutor = Executors.newSingleThreadExecutor();

        BarcodeScannerOptions options = new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                        Barcode.FORMAT_EAN_13,
                        Barcode.FORMAT_EAN_8,
                        Barcode.FORMAT_UPC_A,
                        Barcode.FORMAT_UPC_E,
                        Barcode.FORMAT_CODE_128,
                        Barcode.FORMAT_CODE_39
                )
                .build();
        barcodeScanner = BarcodeScanning.getClient(options);

        binding.btnCancelScan.setOnClickListener(v -> finish());
        binding.btnManualBarcode.setOnClickListener(v -> showManualEntryDialog());
        binding.btnToggleTorch.setOnClickListener(v -> {
            if (boundCamera != null && boundCamera.getCameraInfo().hasFlashUnit()) {
                torchOn = !torchOn;
                boundCamera.getCameraControl().enableTorch(torchOn);
                binding.btnToggleTorch.setText(torchOn ? "Flash On" : "Flash");
            } else {
                Toast.makeText(this, "Flash not available on this device", Toast.LENGTH_SHORT).show();
            }
        });

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(cameraExecutor, this::analyzeImage);

                cameraProvider.unbindAll();
                boundCamera = cameraProvider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                );
            } catch (Exception e) {
                binding.tvScanStatus.setText("Camera unavailable (" + e.getMessage() + "). Use manual entry.");
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void analyzeImage(ImageProxy imageProxy) {
        if (resultDelivered || imageProxy.getImage() == null) {
            imageProxy.close();
            return;
        }
        InputImage image = InputImage.fromMediaImage(
                imageProxy.getImage(),
                imageProxy.getImageInfo().getRotationDegrees()
        );
        barcodeScanner.process(image)
                .addOnSuccessListener(barcodes -> {
                    if (resultDelivered || barcodes == null || barcodes.isEmpty()) return;
                    for (Barcode bc : barcodes) {
                        String raw = bc.getRawValue();
                        if (raw != null && !raw.trim().isEmpty()) {
                            long now = System.currentTimeMillis();
                            if (raw.equals(lastScanValue) && (now - lastScanTimestamp) < 1500) {
                                return;
                            }
                            lastScanValue = raw;
                            lastScanTimestamp = now;
                            deliverBarcode(raw.trim());
                            break;
                        }
                    }
                })
                .addOnCompleteListener(task -> imageProxy.close());
    }

    private void deliverBarcode(String code) {
        if (resultDelivered) return;
        resultDelivered = true;
        Intent data = new Intent();
        data.putExtra(EXTRA_BARCODE, code);
        setResult(RESULT_OK, data);
        finish();
    }

    private void showManualEntryDialog() {
        final TextInputEditText input = new TextInputEditText(this);
        input.setHint("e.g. 8901001000018");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("Enter Barcode Number")
                .setView(input)
                .setPositiveButton("Use Barcode", (d, w) -> {
                    String val = input.getText() != null ? input.getText().toString().trim() : "";
                    if (!val.isEmpty()) {
                        deliverBarcode(val);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (barcodeScanner != null) barcodeScanner.close();
        if (cameraExecutor != null) cameraExecutor.shutdown();
    }
}
