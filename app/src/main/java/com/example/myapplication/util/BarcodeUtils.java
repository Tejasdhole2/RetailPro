package com.example.myapplication.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.print.pdf.PrintedPdfDocument;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.io.FileOutputStream;
import java.io.IOException;

public final class BarcodeUtils {
    private BarcodeUtils() {}

    public static Bitmap generateBarcodeBitmap(String value, int width, int height) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String code = value.trim();
        BarcodeFormat format = BarcodeFormat.CODE_128;
        if (code.matches("\\d{13}") && isValidEan13(code)) {
            format = BarcodeFormat.EAN_13;
        } else if (code.matches("\\d{8}") && isValidEan8(code)) {
            format = BarcodeFormat.EAN_8;
        }

        try {
            BitMatrix matrix = new MultiFormatWriter().encode(code, format, width, height);
            Bitmap bmp = Bitmap.createBitmap(width, height + 44, Bitmap.Config.ARGB_8888);
            bmp.eraseColor(Color.WHITE);
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    if (matrix.get(x, y)) {
                        bmp.setPixel(x, y, Color.BLACK);
                    }
                }
            }
            Canvas canvas = new Canvas(bmp);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.BLACK);
            paint.setTextSize(26f);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(code, width / 2f, height + 32f, paint);
            return bmp;
        } catch (Exception e) {
            if (format != BarcodeFormat.CODE_128) {
                try {
                    BitMatrix matrix = new MultiFormatWriter().encode(code, BarcodeFormat.CODE_128, width, height);
                    Bitmap bmp = Bitmap.createBitmap(width, height + 44, Bitmap.Config.ARGB_8888);
                    bmp.eraseColor(Color.WHITE);
                    for (int x = 0; x < width; x++) {
                        for (int y = 0; y < height; y++) {
                            if (matrix.get(x, y)) {
                                bmp.setPixel(x, y, Color.BLACK);
                            }
                        }
                    }
                    Canvas canvas = new Canvas(bmp);
                    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    paint.setColor(Color.BLACK);
                    paint.setTextSize(26f);
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(code, width / 2f, height + 32f, paint);
                    return bmp;
                } catch (Exception ignored) {
                    return null;
                }
            }
            return null;
        }
    }

    public static void printBarcodeLabel(Context context, String productName, String priceText, Bitmap barcodeBmp) {
        PrintManager printManager = (PrintManager) context.getSystemService(Context.PRINT_SERVICE);
        if (printManager == null || barcodeBmp == null) return;

        printManager.print("Barcode_" + productName, new PrintDocumentAdapter() {
            private PrintedPdfDocument pdfDocument;

            @Override
            public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                                 CancellationSignal cancellationSignal, LayoutResultCallback callback, Bundle extras) {
                pdfDocument = new PrintedPdfDocument(context, newAttributes);
                if (cancellationSignal.isCanceled()) {
                    callback.onLayoutCancelled();
                    return;
                }
                PrintDocumentInfo info = new PrintDocumentInfo.Builder("barcode_label.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(1)
                        .build();
                callback.onLayoutFinished(info, true);
            }

            @Override
            public void onWrite(PageRange[] pages, ParcelFileDescriptor destination,
                                CancellationSignal cancellationSignal, WriteResultCallback callback) {
                android.graphics.pdf.PdfDocument.Page page = pdfDocument.startPage(0);
                Canvas canvas = page.getCanvas();
                Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                titlePaint.setColor(Color.BLACK);
                titlePaint.setTextSize(16f);
                titlePaint.setFakeBoldText(true);
                canvas.drawText(productName, 40f, 50f, titlePaint);
                titlePaint.setFakeBoldText(false);
                titlePaint.setTextSize(14f);
                canvas.drawText(priceText, 40f, 75f, titlePaint);
                Rect dest = new Rect(40, 90, 340, 210);
                canvas.drawBitmap(barcodeBmp, null, dest, null);
                pdfDocument.finishPage(page);

                try (FileOutputStream out = new FileOutputStream(destination.getFileDescriptor())) {
                    pdfDocument.writeTo(out);
                    callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
                } catch (IOException e) {
                    callback.onWriteFailed(e.getMessage());
                } finally {
                    pdfDocument.close();
                    pdfDocument = null;
                }
            }
        }, null);
    }

    private static boolean isValidEan13(String code) {
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = code.charAt(i) - '0';
            sum += (i % 2 == 0) ? d : d * 3;
        }
        int check = (10 - (sum % 10)) % 10;
        return check == (code.charAt(12) - '0');
    }

    private static boolean isValidEan8(String code) {
        int sum = 0;
        for (int i = 0; i < 7; i++) {
            int d = code.charAt(i) - '0';
            sum += (i % 2 == 0) ? d * 3 : d;
        }
        int check = (10 - (sum % 10)) % 10;
        return check == (code.charAt(7) - '0');
    }
}
