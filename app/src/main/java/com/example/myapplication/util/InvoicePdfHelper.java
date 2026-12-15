package com.example.myapplication.util;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import androidx.core.content.FileProvider;
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.BillItemDto;
import com.example.myapplication.data.model.ShopSettingsDto;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;

public final class InvoicePdfHelper {
    private InvoicePdfHelper() {}

    public static File generateInvoicePdf(Context context, BillDto bill, ShopSettingsDto shop) throws IOException {
        PdfDocument document = new PdfDocument();
        PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(595, 842, 1).create();
        PdfDocument.Page page = document.startPage(pageInfo);
        Canvas canvas = page.getCanvas();

        Paint bold = new Paint(Paint.ANTI_ALIAS_FLAG);
        bold.setColor(Color.BLACK);
        bold.setFakeBoldText(true);

        Paint normal = new Paint(Paint.ANTI_ALIAS_FLAG);
        normal.setColor(Color.DKGRAY);
        normal.setTextSize(12f);

        Paint linePaint = new Paint();
        linePaint.setColor(Color.LTGRAY);
        linePaint.setStrokeWidth(1f);

        float y = 50f;
        String shopName = (shop != null && shop.shopName != null) ? shop.shopName : "RetailPro Mart";
        String currency = (shop != null && shop.currencySymbol != null) ? shop.currencySymbol : "₹";

        bold.setTextSize(20f);
        canvas.drawText(shopName, 40f, y, bold);
        y += 20f;

        if (shop != null && shop.address != null) {
            canvas.drawText(shop.address, 40f, y, normal);
            y += 16f;
        }
        StringBuilder metaLine = new StringBuilder();
        if (shop != null && shop.phone != null && !shop.phone.isEmpty()) {
            metaLine.append("Ph: ").append(shop.phone).append("   ");
        }
        if (shop != null && shop.gstin != null && !shop.gstin.isEmpty()) {
            metaLine.append("GSTIN: ").append(shop.gstin);
        }
        if (metaLine.length() > 0) {
            canvas.drawText(metaLine.toString(), 40f, y, normal);
            y += 18f;
        }

        canvas.drawLine(40f, y, 555f, y, linePaint);
        y += 24f;

        bold.setTextSize(15f);
        canvas.drawText("TAX INVOICE: " + bill.invoiceNumber, 40f, y, bold);
        y += 18f;
        canvas.drawText("Date: " + (bill.billedAt != null ? bill.billedAt.replace("T", " ") : ""), 40f, y, normal);
        y += 16f;
        canvas.drawText("Customer: " + (bill.customerName != null ? bill.customerName : "Walk-in Customer"), 40f, y, normal);
        y += 16f;
        canvas.drawText("Payment: " + (bill.paymentMethod != null ? bill.paymentMethod : "CASH"), 40f, y, normal);
        y += 20f;

        canvas.drawLine(40f, y, 555f, y, linePaint);
        y += 18f;

        bold.setTextSize(12f);
        canvas.drawText("Item", 40f, y, bold);
        canvas.drawText("Qty", 290f, y, bold);
        canvas.drawText("Rate", 345f, y, bold);
        canvas.drawText("GST", 420f, y, bold);
        canvas.drawText("Total", 495f, y, bold);
        y += 10f;
        canvas.drawLine(40f, y, 555f, y, linePaint);
        y += 18f;

        List<BillItemDto> items = bill.items;
        if (items != null) {
            for (BillItemDto item : items) {
                if (y > 760f) break;
                String name = item.productName != null ? item.productName : "Item";
                if (name.length() > 34) name = name.substring(0, 31) + "...";
                canvas.drawText(name, 40f, y, normal);
                canvas.drawText(String.valueOf(item.quantity), 290f, y, normal);
                canvas.drawText(CurrencyUtils.format(item.unitPrice, currency), 340f, y, normal);
                canvas.drawText(CurrencyUtils.format(item.gstAmount, currency), 415f, y, normal);
                canvas.drawText(CurrencyUtils.format(item.lineTotal, currency), 485f, y, normal);
                y += 20f;
            }
        }

        y += 8f;
        canvas.drawLine(40f, y, 555f, y, linePaint);
        y += 20f;

        canvas.drawText("Subtotal:", 380f, y, normal);
        canvas.drawText(CurrencyUtils.format(bill.subtotal, currency), 485f, y, normal);
        y += 18f;
        canvas.drawText("Discount:", 380f, y, normal);
        canvas.drawText("- " + CurrencyUtils.format(bill.discountAmount, currency), 485f, y, normal);
        y += 18f;
        canvas.drawText("Total GST:", 380f, y, normal);
        canvas.drawText(CurrencyUtils.format(bill.gstAmount, currency), 485f, y, normal);
        y += 22f;

        bold.setTextSize(14f);
        canvas.drawText("Grand Total:", 365f, y, bold);
        canvas.drawText(CurrencyUtils.format(bill.totalAmount, currency), 480f, y, bold);
        y += 32f;

        String footer = (shop != null && shop.receiptFooter != null)
                ? shop.receiptFooter
                : "Thank you for shopping with us!";
        canvas.drawText(footer, 40f, y, normal);

        document.finishPage(page);

        File dir = new File(context.getCacheDir(), "exports");
        if (!dir.exists()) dir.mkdirs();
        File pdfFile = new File(dir, bill.invoiceNumber + ".pdf");
        try (FileOutputStream fos = new FileOutputStream(pdfFile)) {
            document.writeTo(fos);
        } finally {
            document.close();
        }
        return pdfFile;
    }

    public static void shareFile(Context context, File file, String mimeType, String title) {
        Uri uri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                file
        );
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(mimeType);
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(Intent.createChooser(intent, title));
    }

    public static void openPdf(Context context, File file) {
        Uri uri = FileProvider.getUriForFile(
                context,
                context.getPackageName() + ".fileprovider",
                file
        );
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/pdf");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(Intent.createChooser(intent, "Open Invoice PDF"));
    }

    public static void printPdfFile(Context context, File pdfFile, String jobName) {
        PrintManager printManager = (PrintManager) context.getSystemService(Context.PRINT_SERVICE);
        if (printManager == null) return;

        printManager.print(jobName, new PrintDocumentAdapter() {
            @Override
            public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                                 CancellationSignal cancellationSignal, LayoutResultCallback callback, Bundle extras) {
                if (cancellationSignal.isCanceled()) {
                    callback.onLayoutCancelled();
                    return;
                }
                PrintDocumentInfo info = new PrintDocumentInfo.Builder(pdfFile.getName())
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .build();
                callback.onLayoutFinished(info, true);
            }

            @Override
            public void onWrite(PageRange[] pages, ParcelFileDescriptor destination,
                                CancellationSignal cancellationSignal, WriteResultCallback callback) {
                try (FileInputStream in = new FileInputStream(pdfFile);
                     FileOutputStream out = new FileOutputStream(destination.getFileDescriptor())) {
                    byte[] buf = new byte[4096];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                    }
                    callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                } catch (IOException e) {
                    callback.onWriteFailed(e.getMessage());
                }
            }
        }, null);
    }
}
