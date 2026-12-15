package com.example.myapplication.ui.more;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import com.example.myapplication.BuildConfig;
import com.example.myapplication.R;
import com.example.myapplication.data.local.PendingBillEntity;
import com.example.myapplication.data.local.PendingSyncEntity;
import com.example.myapplication.data.model.ShopSettingsDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.data.sync.ConnectionStatus;
import com.example.myapplication.data.sync.ConnectionStatusManager;
import com.example.myapplication.databinding.ActivitySettingsBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.ui.auth.LoginActivity;
import com.example.myapplication.ui.operations.StaffActivity;
import com.example.myapplication.util.InvoicePdfHelper;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class SettingsActivity extends BaseActivity {
    private ActivitySettingsBinding binding;
    private RetailRepository repo;
    private SessionManager session;
    private android.net.Uri pendingQrCameraUri;

    private final androidx.activity.result.ActivityResultLauncher<String> qrGalleryLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) uploadQrFromUri(uri);
            });

    private final androidx.activity.result.ActivityResultLauncher<android.net.Uri> qrCameraLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.TakePicture(), ok -> {
                if (Boolean.TRUE.equals(ok) && pendingQrCameraUri != null) {
                    uploadQrFromUri(pendingQrCameraUri);
                }
            });

    private final androidx.activity.result.ActivityResultLauncher<String> qrCamPermLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) launchQrCamera();
                else Toast.makeText(this, "Camera permission needed to scan/capture QR", Toast.LENGTH_SHORT).show();
            });

    private final androidx.activity.result.ActivityResultLauncher<String> restoreFileLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) restoreFromUri(uri);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        repo = new RetailRepository(this);
        session = new SessionManager(this);

        boolean isAdmin = session.isAdmin();
        binding.btnSaveShopSettings.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        binding.cardStaffManagement.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        binding.cardBackupRestore.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        binding.layoutQrUpload.setVisibility(isAdmin ? View.VISIBLE : View.GONE);

        // Lock shop/invoice/tax fields for non-admin staff
        if (!isAdmin) {
            binding.etShopName.setEnabled(false);
            binding.etShopAddress.setEnabled(false);
            binding.etShopPhone.setEnabled(false);
            binding.etUpiId.setEnabled(false);
            binding.etInvoicePrefix.setEnabled(false);
            binding.etReceiptFooter.setEnabled(false);
            binding.etGstin.setEnabled(false);
            binding.etDefaultGst.setEnabled(false);
        }

        // User Profile summary & actions
        refreshUserSummary();
        binding.btnEditUserProfile.setOnClickListener(v -> showEditProfileDialog());
        binding.btnChangePassword.setOnClickListener(v -> showChangePasswordDialog());

        // Staff Management
        binding.btnManageStaff.setOnClickListener(v ->
                startActivity(new Intent(this, StaffActivity.class)));
        binding.btnRegisterUser.setOnClickListener(v -> showRegisterUserDialog());

        // QR upload
        binding.btnUploadQrGallery.setOnClickListener(v -> qrGalleryLauncher.launch("image/*"));
        binding.btnTakeQrPhoto.setOnClickListener(v -> {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                launchQrCamera();
            } else {
                qrCamPermLauncher.launch(android.Manifest.permission.CAMERA);
            }
        });

        // Font scale selection
        float scale = session.getFontScale();
        if (scale >= 1.25f) binding.chipFontXl.setChecked(true);
        else if (scale >= 1.1f) binding.chipFontLarge.setChecked(true);
        else binding.chipFontNormal.setChecked(true);

        binding.chipGroupFont.setOnCheckedStateChangeListener((g, ids) -> {
            float newScale = 1.0f;
            if (ids.contains(R.id.chipFontLarge)) newScale = 1.15f;
            else if (ids.contains(R.id.chipFontXl)) newScale = 1.30f;
            if (Math.abs(newScale - session.getFontScale()) > 0.01f) {
                session.setFontScale(newScale);
                recreate();
            }
        });

        // Theme selection
        if (session.getThemeMode() == AppCompatDelegate.MODE_NIGHT_YES) {
            binding.chipThemeDark.setChecked(true);
        } else {
            binding.chipThemeLight.setChecked(true);
        }

        binding.chipGroupTheme.setOnCheckedStateChangeListener((g, ids) -> {
            int mode = ids.contains(R.id.chipThemeDark)
                    ? AppCompatDelegate.MODE_NIGHT_YES
                    : AppCompatDelegate.MODE_NIGHT_NO;
            if (mode != session.getThemeMode()) {
                session.setThemeMode(mode);
            }
        });

        binding.switchLowStockAlerts.setChecked(session.isLowStockNotifyEnabled());
        binding.switchLowStockAlerts.setOnCheckedChangeListener((btn, checked) ->
                session.setLowStockNotifyEnabled(checked));

        // Language selector
        String lang = session.getLanguageCode();
        if ("hi".equals(lang)) binding.chipLangHi.setChecked(true);
        else if ("mr".equals(lang)) binding.chipLangMr.setChecked(true);
        else binding.chipLangEn.setChecked(true);

        binding.chipGroupLanguage.setOnCheckedStateChangeListener((g, ids) -> {
            String nextLang = "en";
            if (ids.contains(R.id.chipLangHi)) nextLang = "hi";
            else if (ids.contains(R.id.chipLangMr)) nextLang = "mr";
            if (!nextLang.equals(session.getLanguageCode())) {
                session.setLanguageCode(nextLang);
                recreate();
            }
        });

        // Thermal printer settings
        if (session.getPrinterWidthMm() >= 80) binding.chipPrinter80.setChecked(true);
        else binding.chipPrinter58.setChecked(true);
        updatePrinterSummary();

        binding.chipGroupPrinterWidth.setOnCheckedStateChangeListener((g, ids) -> {
            int w = ids.contains(R.id.chipPrinter80) ? 80 : 58;
            session.setPrinterWidthMm(w);
            updatePrinterSummary();
        });
        binding.btnSelectPrinter.setOnClickListener(v -> pickBluetoothPrinter());
        binding.btnTestPrint.setOnClickListener(v -> runTestThermalPrint());

        // Synchronization status (URL-free, real status)
        ConnectionStatusManager.getInstance().getStatus().observe(this, this::renderSyncStatus);
        ConnectionStatusManager.getInstance().checkHealthAsync(this);
        binding.btnSyncPending.setOnClickListener(v -> repo.syncPendingBills().observe(this, res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            String msg = res.data != null ? res.data : res.message;
            Toast.makeText(this, msg != null ? msg : "Sync complete", Toast.LENGTH_SHORT).show();
            ConnectionStatusManager.getInstance().refreshPendingCountAsync(this);
        }));
        binding.btnViewSyncQueue.setOnClickListener(v -> showSyncQueueDialog());

        // Save shop/invoice/tax settings
        binding.btnSaveShopSettings.setOnClickListener(v -> saveShopSettings());

        // Backup & Restore
        binding.btnBackupData.setOnClickListener(v -> runBackup());
        binding.btnRestoreData.setOnClickListener(v -> restoreFileLauncher.launch("application/json"));

        // About Application (no URLs or technical database internals)
        binding.tvAboutApp.setText(
                getString(R.string.app_name) + " v" + BuildConfig.VERSION_NAME
                        + "\nSmart POS, GST Billing & Inventory Management"
                        + "\nAutomatic Cloud Synchronization Enabled"
        );

        // Logout
        binding.btnSettingsLogout.setOnClickListener(v ->
                new AlertDialog.Builder(this)
                        .setTitle("Log Out?")
                        .setMessage("Are you sure you want to log out of RetailPro Electricals?")
                        .setPositiveButton("Log Out", (d, w) -> {
                            repo.notifyLogoutAsync();
                            repo.clearMasterCachesAsync();
                            session.clearSession();
                            Intent intent = new Intent(this, LoginActivity.class);
                            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            finish();
                        })
                        .setNegativeButton("Cancel", null)
                        .show());

        loadSettings();
    }

    private void refreshUserSummary() {
        String role = session.isAdmin() ? "Administrator" : "Staff";
        String contact = session.getPhone().isEmpty() ? session.getEmail() : session.getPhone();
        binding.tvUserProfileSummary.setText(
                session.getFullName() + " (@" + session.getUsername() + ") • " + role
                        + (contact != null && !contact.isEmpty() ? "\nContact: " + contact : "")
        );
    }

    private void renderSyncStatus(ConnectionStatus status) {
        if (binding == null || status == null) return;
        switch (status.state) {
            case CONNECTED:
                binding.tvSyncBadge.setBackgroundResource(R.drawable.bg_badge_success);
                binding.tvSyncBadge.setTextColor(getColor(R.color.rp_success));
                binding.tvSyncBadge.setText("Connected");
                break;
            case SYNCHRONIZING:
                binding.tvSyncBadge.setBackgroundResource(R.drawable.bg_badge_amber);
                binding.tvSyncBadge.setTextColor(getColor(R.color.rp_warning));
                binding.tvSyncBadge.setText("Synchronizing...");
                break;
            case OFFLINE:
                binding.tvSyncBadge.setBackgroundResource(R.drawable.bg_badge_error);
                binding.tvSyncBadge.setTextColor(getColor(R.color.rp_error));
                binding.tvSyncBadge.setText("Offline");
                break;
            case CONNECTION_ERROR:
            default:
                binding.tvSyncBadge.setBackgroundResource(R.drawable.bg_badge_error);
                binding.tvSyncBadge.setTextColor(getColor(R.color.rp_error));
                binding.tvSyncBadge.setText("Connection Error");
                break;
        }
        String lastSyncStr = status.lastSyncMillis > 0
                ? new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(new Date(status.lastSyncMillis))
                : "Not synced yet";
        binding.tvSettingsSyncStatus.setText(
                "Pending offline records: " + status.pendingCount
                        + "\nLast synced: " + lastSyncStr
        );
    }

    private void showSyncQueueDialog() {
        repo.getPendingBills().observe(this, bills -> repo.getPendingSyncOps().observe(this, ops -> {
            List<String> lines = new ArrayList<>();
            if (bills != null) {
                for (PendingBillEntity b : bills) {
                    lines.add("[BILL] " + (b.customerName != null ? b.customerName : "Walk-in")
                            + " • " + b.syncStatus
                            + (b.lastError != null ? " (" + b.lastError + ")" : ""));
                }
            }
            if (ops != null) {
                for (PendingSyncEntity op : ops) {
                    lines.add("[" + op.entityType + " " + op.operationType + "] " + op.summaryText
                            + " • " + op.syncStatus
                            + (op.lastError != null ? " (" + op.lastError + ")" : ""));
                }
            }
            if (lines.isEmpty()) {
                Toast.makeText(this, "Sync queue is empty. Everything is up to date.", Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Pending Sync Queue (" + lines.size() + ")")
                    .setItems(lines.toArray(new String[0]), null)
                    .setPositiveButton("Sync All Now", (d, w) -> binding.btnSyncPending.performClick())
                    .setNegativeButton("Close", null)
                    .show();
        }));
    }

    private void loadSettings() {
        repo.getSettings().observe(this, res -> {
            if (res != null && res.data != null) {
                ShopSettingsDto s = res.data;
                binding.etShopName.setText(s.shopName);
                binding.etShopAddress.setText(s.address);
                binding.etShopPhone.setText(s.phone);
                binding.etGstin.setText(s.gstin);
                binding.etInvoicePrefix.setText(s.invoicePrefix);
                binding.etDefaultGst.setText(String.valueOf(s.defaultGstPercent));
                binding.etReceiptFooter.setText(s.receiptFooter);
                binding.etUpiId.setText(s.upiId);
                if (s.paymentQrUrl != null && !s.paymentQrUrl.isEmpty()) {
                    binding.ivQrPreview.setPadding(0, 0, 0, 0);
                    com.example.myapplication.util.ImageLoader.loadProductImage(this, binding.ivQrPreview, s.paymentQrUrl);
                }
            }
        });
    }

    private void showEditProfileDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etName = new EditText(this);
        etName.setHint("Full Name");
        etName.setText(session.getFullName());
        box.addView(etName);

        EditText etPhone = new EditText(this);
        etPhone.setHint("Phone");
        etPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        etPhone.setText(session.getPhone());
        box.addView(etPhone);

        EditText etEmail = new EditText(this);
        etEmail.setHint("Email");
        etEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        etEmail.setText(session.getEmail());
        box.addView(etEmail);

        new AlertDialog.Builder(this)
                .setTitle("Edit User Profile")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    Map<String, Object> body = new HashMap<>();
                    body.put("full_name", etName.getText().toString().trim());
                    body.put("phone", etPhone.getText().toString().trim());
                    body.put("email", etEmail.getText().toString().trim());
                    repo.updateProfile(body).observe(this, res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS) {
                            refreshUserSummary();
                            Toast.makeText(this, "Profile updated!", Toast.LENGTH_SHORT).show();
                        } else if (res.message != null) {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchQrCamera() {
        try {
            File dir = new File(getCacheDir(), "exports");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "qr_cam_" + System.currentTimeMillis() + ".jpg");
            pendingQrCameraUri = androidx.core.content.FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", f);
            qrCameraLauncher.launch(pendingQrCameraUri);
        } catch (Exception e) {
            Toast.makeText(this, "Camera unavailable: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void uploadQrFromUri(android.net.Uri uri) {
        try (java.io.InputStream is = getContentResolver().openInputStream(uri)) {
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(is);
            if (bmp == null) return;
            binding.ivQrPreview.setPadding(0, 0, 0, 0);
            binding.ivQrPreview.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            binding.ivQrPreview.setImageBitmap(bmp);
            repo.uploadPaymentQr(bmp).observe(this, res -> {
                if (res == null || res.status == Resource.Status.LOADING) return;
                if (res.status == Resource.Status.SUCCESS) {
                    Toast.makeText(this, "Payment QR uploaded!", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                }
            });
        } catch (Exception e) {
            Toast.makeText(this, "Failed to read QR image", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveShopSettings() {
        Map<String, Object> body = new HashMap<>();
        body.put("shop_name", textOf(binding.etShopName));
        body.put("address", textOf(binding.etShopAddress));
        body.put("phone", textOf(binding.etShopPhone));
        body.put("gstin", textOf(binding.etGstin));
        body.put("invoice_prefix", textOf(binding.etInvoicePrefix));
        body.put("receipt_footer", textOf(binding.etReceiptFooter));
        body.put("upi_id", textOf(binding.etUpiId));
        try {
            body.put("default_gst_percent", Double.parseDouble(textOf(binding.etDefaultGst)));
        } catch (Exception ignored) {}
        body.put("low_stock_alerts_enabled", binding.switchLowStockAlerts.isChecked());
        body.put("printer_width_mm", session.getPrinterWidthMm());
        body.put("printer_name", session.getPrinterName());

        repo.updateSettings(body).observe(this, res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            if (res.status == Resource.Status.SUCCESS) {
                session.setShopName(textOf(binding.etShopName));
                Toast.makeText(this, "Shop, invoice & tax settings saved!", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showChangePasswordDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etCurr = new EditText(this);
        etCurr.setHint("Current Password");
        etCurr.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(etCurr);

        EditText etNew = new EditText(this);
        etNew.setHint("New Password (min 6 chars)");
        etNew.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(etNew);

        new AlertDialog.Builder(this)
                .setTitle("Change Password")
                .setView(box)
                .setPositiveButton("Update", (d, w) -> {
                    Map<String, String> body = new HashMap<>();
                    body.put("current_password", etCurr.getText().toString());
                    body.put("new_password", etNew.getText().toString());
                    repo.changePassword(body).observe(this, res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Password changed! Please sign in again.", Toast.LENGTH_LONG).show();
                            repo.clearMasterCachesAsync();
                            session.clearSession();
                            Intent intent = new Intent(this, LoginActivity.class);
                            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            finish();
                        } else {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showRegisterUserDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etFullName = new EditText(this);
        etFullName.setHint("Full Name *");
        box.addView(etFullName);

        EditText etUsername = new EditText(this);
        etUsername.setHint("Username *");
        box.addView(etUsername);

        EditText etPassword = new EditText(this);
        etPassword.setHint("Password (min 6 chars) *");
        etPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(etPassword);

        android.widget.Spinner spRole = new android.widget.Spinner(this);
        spRole.setAdapter(new android.widget.ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, new String[]{"staff", "admin"}));
        box.addView(spRole);

        new AlertDialog.Builder(this)
                .setTitle("Add New User")
                .setView(box)
                .setPositiveButton("Create User", (d, w) -> {
                    Map<String, Object> body = new HashMap<>();
                    body.put("full_name", etFullName.getText().toString().trim());
                    body.put("username", etUsername.getText().toString().trim());
                    body.put("password", etPassword.getText().toString());
                    body.put("role", spRole.getSelectedItem().toString());
                    repo.registerUser(body).observe(this, res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "User created successfully!", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runBackup() {
        repo.backupData().observe(this, res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            if (res.status == Resource.Status.SUCCESS && res.data != null) {
                try {
                    String json = new Gson().toJson(res.data);
                    File dir = new File(getCacheDir(), "exports");
                    if (!dir.exists()) dir.mkdirs();
                    File f = new File(dir, "retailpro_backup.json");
                    try (FileOutputStream fos = new FileOutputStream(f)) {
                        fos.write(json.getBytes(StandardCharsets.UTF_8));
                    }
                    InvoicePdfHelper.shareFile(this, f, "application/json", "Save RetailPro Backup");
                } catch (Exception e) {
                    Toast.makeText(this, "Backup failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            } else if (res.message != null) {
                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void restoreFromUri(android.net.Uri uri) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(getContentResolver().openInputStream(uri), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            Type mapType = new TypeToken<Map<String, Object>>() {}.getType();
            Map<String, Object> payload = new Gson().fromJson(sb.toString(), mapType);
            if (payload == null) {
                Toast.makeText(this, "Invalid backup JSON file.", Toast.LENGTH_LONG).show();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Restore Backup?")
                    .setMessage("This will restore shop settings and categories from the selected backup file.")
                    .setPositiveButton("Restore", (d, w) -> repo.restoreData(payload).observe(this, res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Backup restored successfully!", Toast.LENGTH_SHORT).show();
                            loadSettings();
                        } else {
                            Toast.makeText(this, res.message != null ? res.message : "Restore failed", Toast.LENGTH_LONG).show();
                        }
                    }))
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "Could not read backup file: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void updatePrinterSummary() {
        String pName = session.getPrinterName();
        binding.tvSelectedPrinter.setText("Printer: "
                + (pName != null && !pName.isEmpty() ? pName : "Not selected")
                + " (" + session.getPrinterWidthMm() + "mm)");
    }

    private final androidx.activity.result.ActivityResultLauncher<String> btPermLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) showPairedPrintersDialog();
                else Toast.makeText(this, "Bluetooth permission required to pick printer", Toast.LENGTH_SHORT).show();
            });

    private void pickBluetoothPrinter() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                && androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_CONNECT)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            btPermLauncher.launch(android.Manifest.permission.BLUETOOTH_CONNECT);
            return;
        }
        showPairedPrintersDialog();
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void showPairedPrintersDialog() {
        java.util.List<android.bluetooth.BluetoothDevice> devices =
                com.example.myapplication.util.EscPosPrinterHelper.getPairedPrinters(this);
        if (devices.isEmpty()) {
            Toast.makeText(this, "No paired Bluetooth printers found. Pair your 58mm/80mm printer in Android Bluetooth settings first.", Toast.LENGTH_LONG).show();
            return;
        }
        String[] labels = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            String name = devices.get(i).getName();
            labels[i] = (name != null ? name : "Printer") + " (" + devices.get(i).getAddress() + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("Select Thermal Printer")
                .setItems(labels, (d, which) -> {
                    android.bluetooth.BluetoothDevice chosen = devices.get(which);
                    session.setPrinter(chosen.getName(), chosen.getAddress());
                    updatePrinterSummary();
                    Toast.makeText(this, "Selected " + chosen.getName(), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runTestThermalPrint() {
        String addr = session.getPrinterAddress();
        if (addr == null || addr.isEmpty()) {
            Toast.makeText(this, "Please select a paired thermal printer first.", Toast.LENGTH_SHORT).show();
            return;
        }
        com.example.myapplication.util.EscPosPrinterHelper.printTestAsync(
                this, addr, session.getPrinterWidthMm(), textOf(binding.etShopName),
                (ok, msg) -> runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show())
        );
    }

    private String textOf(EditText et) {
        return et.getText() != null ? et.getText().toString().trim() : "";
    }
}
