package com.example.myapplication.ui.billing;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import com.example.myapplication.R;
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.BillItemDto;
import com.example.myapplication.data.model.ShopSettingsDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityInvoiceBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.InvoicePdfHelper;
import com.example.myapplication.util.Resource;
import java.io.File;

public class InvoiceActivity extends BaseActivity {
    public static final String EXTRA_BILL_ID = "extra_bill_id";

    private ActivityInvoiceBinding binding;
    private BillDto bill;
    private ShopSettingsDto shop;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityInvoiceBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        int billId = getIntent().getIntExtra(EXTRA_BILL_ID, -1);
        if (billId <= 0) {
            Toast.makeText(this, "Invalid invoice ID", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        RetailRepository repo = new RetailRepository(this);
        repo.getInvoice(billId).observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.progressInvoice.setVisibility(View.VISIBLE);
            } else if (res.status == Resource.Status.SUCCESS && res.data != null) {
                binding.progressInvoice.setVisibility(View.GONE);
                bill = res.data.bill;
                shop = res.data.shop;
                renderInvoice();
            } else {
                binding.progressInvoice.setVisibility(View.GONE);
                Toast.makeText(this, res.message != null ? res.message : "Failed to load invoice", Toast.LENGTH_LONG).show();
            }
        });

        binding.btnViewPdf.setOnClickListener(v -> exportPdfAction("view"));
        binding.btnSharePdf.setOnClickListener(v -> shareMenu());
        binding.btnPrintPdf.setOnClickListener(v -> printMenu());

        boolean isAdmin = new com.example.myapplication.util.SessionManager(this).isAdmin();
        if (isAdmin) {
            binding.toolbar.inflateMenu(R.menu.invoice_toolbar_menu);
            binding.toolbar.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == R.id.action_delete_invoice) {
                    confirmDeleteInvoice(repo);
                    return true;
                }
                return false;
            });
        }
    }

    private void confirmDeleteInvoice(RetailRepository repo) {
        if (bill == null) return;
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Delete Bill " + bill.invoiceNumber + "?")
                .setMessage("This will delete this invoice and restore the sold products back to inventory.")
                .setPositiveButton("Delete Bill", (d, w) -> repo.deleteBill(bill.id).observe(this, delRes -> {
                    if (delRes == null || delRes.status == Resource.Status.LOADING) return;
                    if (delRes.status == Resource.Status.SUCCESS) {
                        Toast.makeText(this, "Bill deleted & stock restored", Toast.LENGTH_SHORT).show();
                        finish();
                    } else {
                        Toast.makeText(this, delRes.message, Toast.LENGTH_LONG).show();
                    }
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void renderInvoice() {
        if (bill == null) return;
        String currency = (shop != null && shop.currencySymbol != null) ? shop.currencySymbol : "₹";

        if (shop != null) {
            binding.tvShopName.setText(shop.shopName);
            StringBuilder sm = new StringBuilder();
            if (shop.address != null && !shop.address.isEmpty()) sm.append(shop.address).append("\n");
            if (shop.phone != null && !shop.phone.isEmpty()) sm.append("Phone: ").append(shop.phone).append("  ");
            if (shop.gstin != null && !shop.gstin.isEmpty()) sm.append("GSTIN: ").append(shop.gstin);
            binding.tvShopMeta.setText(sm.toString().trim());
            binding.tvFooter.setText(shop.receiptFooter != null ? shop.receiptFooter : "Thank you for shopping with us!");
        }

        String invMeta = "Invoice No: " + bill.invoiceNumber
                + "\nDate: " + (bill.billedAt != null ? bill.billedAt.replace("T", " ") : "")
                + "\nCustomer: " + (bill.customerName != null ? bill.customerName : "Walk-in Customer")
                + (bill.customerPhone != null ? " (" + bill.customerPhone + ")" : "")
                + "\nPayment: " + bill.paymentMethod
                + "  •  Status: " + (bill.paymentStatus != null ? bill.paymentStatus : "PAID")
                + (bill.outstandingAmount > 0 ? "\nBalance Due: " + CurrencyUtils.format(bill.outstandingAmount, currency) : "")
                + (bill.loyaltyPointsEarned > 0 ? "\nLoyalty Points Earned: " + bill.loyaltyPointsEarned : "")
                + (bill.paymentReference != null ? " (Ref: " + bill.paymentReference + ")" : "");
        binding.tvInvoiceMeta.setText(invMeta);

        binding.layoutInvoiceItems.removeAllViews();
        if (bill.items != null) {
            for (BillItemDto item : bill.items) {
                TextView tv = new TextView(this);
                tv.setTextSize(15f);
                tv.setTextColor(getColor(R.color.rp_text_primary));
                tv.setPadding(0, 8, 0, 8);
                String extra = "";
                if (item.serialNumber != null && !item.serialNumber.isEmpty()) {
                    extra += "  |  SN: " + item.serialNumber;
                }
                if (item.warrantyMonths > 0) {
                    extra += "  |  Warranty: " + item.warrantyMonths + "m";
                }
                tv.setText(item.productName
                        + "\n  " + item.quantity + " × " + CurrencyUtils.format(item.unitPrice, currency)
                        + "  |  GST " + (int) item.gstPercent + "% (" + CurrencyUtils.format(item.gstAmount, currency) + ")"
                        + extra
                        + "  =  " + CurrencyUtils.format(item.lineTotal, currency));
                binding.layoutInvoiceItems.addView(tv);
            }
        }

        String totals = "Subtotal: " + CurrencyUtils.format(bill.subtotal, currency)
                + "\nDiscount: - " + CurrencyUtils.format(bill.discountAmount, currency)
                + "\nTotal GST: " + CurrencyUtils.format(bill.gstAmount, currency)
                + "\n\nGRAND TOTAL: " + CurrencyUtils.format(bill.totalAmount, currency);
        binding.tvTotalsSummary.setText(totals);
    }

    private void shareMenu() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Share Invoice")
                .setItems(new String[]{"Share via WhatsApp", "Share PDF (All Apps)"}, (d, which) -> {
                    if (which == 0) shareViaWhatsapp();
                    else exportPdfAction("share");
                })
                .show();
    }

    private void printMenu() {
        com.example.myapplication.util.SessionManager sm = new com.example.myapplication.util.SessionManager(this);
        String pAddr = sm.getPrinterAddress();
        if (pAddr != null && !pAddr.isEmpty()) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Print Invoice")
                    .setItems(new String[]{
                            "Bluetooth Thermal (" + sm.getPrinterWidthMm() + "mm: " + sm.getPrinterName() + ")",
                            "Standard PDF Print"
                    }, (d, which) -> {
                        if (which == 0) {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                                    && androidx.core.content.ContextCompat.checkSelfPermission(
                                    this, android.Manifest.permission.BLUETOOTH_CONNECT)
                                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                androidx.core.app.ActivityCompat.requestPermissions(
                                        this,
                                        new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},
                                        1002);
                                return;
                            }
                            com.example.myapplication.util.EscPosPrinterHelper.printReceiptAsync(
                                    this, pAddr, sm.getPrinterWidthMm(), bill, shop,
                                    (ok, msg) -> runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show()));
                        } else {
                            exportPdfAction("print");
                        }
                    })
                    .show();
        } else {
            exportPdfAction("print");
        }
    }

    private void shareViaWhatsapp() {
        if (bill == null) return;
        try {
            File pdf = InvoicePdfHelper.generateInvoicePdf(this, bill, shop);
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", pdf);
            String shopTitle = (shop != null && shop.shopName != null) ? shop.shopName : "RetailPro Electricals";
            String summary = shopTitle + "\nInvoice: " + bill.invoiceNumber
                    + "\nTotal: " + CurrencyUtils.format(bill.totalAmount)
                    + (bill.outstandingAmount > 0 ? "\nBalance Due: " + CurrencyUtils.format(bill.outstandingAmount) : "")
                    + "\nThank you!";
            android.content.Intent wa = new android.content.Intent(android.content.Intent.ACTION_SEND);
            wa.setType("application/pdf");
            wa.setPackage("com.whatsapp");
            wa.putExtra(android.content.Intent.EXTRA_STREAM, uri);
            wa.putExtra(android.content.Intent.EXTRA_TEXT, summary);
            wa.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(wa);
        } catch (android.content.ActivityNotFoundException nf) {
            Toast.makeText(this, "WhatsApp not installed; opening share sheet", Toast.LENGTH_SHORT).show();
            exportPdfAction("share");
        } catch (Exception e) {
            Toast.makeText(this, "Share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void exportPdfAction(String mode) {
        if (bill == null) return;
        try {
            File pdf = InvoicePdfHelper.generateInvoicePdf(this, bill, shop);
            if ("view".equals(mode)) {
                InvoicePdfHelper.openPdf(this, pdf);
            } else if ("share".equals(mode)) {
                InvoicePdfHelper.shareFile(this, pdf, "application/pdf", "Share Invoice " + bill.invoiceNumber);
            } else if ("print".equals(mode)) {
                InvoicePdfHelper.printPdfFile(this, pdf, "Invoice_" + bill.invoiceNumber);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Could not generate PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
