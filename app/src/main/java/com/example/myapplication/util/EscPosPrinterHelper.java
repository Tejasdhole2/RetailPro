package com.example.myapplication.util;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.BillItemDto;
import com.example.myapplication.data.model.ShopSettingsDto;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class EscPosPrinterHelper {
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private EscPosPrinterHelper() {}

    public interface PrintCallback {
        void onComplete(boolean success, String message);
    }

    @SuppressLint("MissingPermission")
    public static List<BluetoothDevice> getPairedPrinters(Context context) {
        List<BluetoothDevice> list = new ArrayList<>();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) return list;
        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        if (bonded != null) {
            list.addAll(bonded);
        }
        return list;
    }

    public static void printReceiptAsync(
            Context context, String deviceAddress, int widthMm, BillDto bill, ShopSettingsDto shop, PrintCallback cb) {
        new Thread(() -> {
            BluetoothSocket socket = null;
            try {
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter == null || !adapter.isEnabled()) {
                    cb.onComplete(false, "Turn on Bluetooth and pair your thermal printer.");
                    return;
                }
                BluetoothDevice device = adapter.getRemoteDevice(deviceAddress);
                socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
                socket.connect();

                OutputStream os = socket.getOutputStream();
                byte[] payload = buildReceiptBytes(widthMm, bill, shop);
                os.write(payload);
                os.flush();
                cb.onComplete(true, "Printed receipt to " + widthMm + "mm thermal printer!");
            } catch (SecurityException se) {
                cb.onComplete(false, "Bluetooth permission required to print.");
            } catch (Exception e) {
                cb.onComplete(false, "Printer connection failed: " + e.getMessage());
            } finally {
                if (socket != null) {
                    try { socket.close(); } catch (Exception ignored) {}
                }
            }
        }).start();
    }

    public static void printTestAsync(Context context, String deviceAddress, int widthMm, String shopName, PrintCallback cb) {
        BillDto testBill = new BillDto();
        testBill.invoiceNumber = "TEST-PRINT";
        testBill.customerName = "Printer Check (" + widthMm + "mm)";
        testBill.paymentMethod = "CASH";
        testBill.subtotal = 100.0;
        testBill.gstAmount = 18.0;
        testBill.totalAmount = 118.0;
        BillItemDto item = new BillItemDto();
        item.productName = "6A Modular Switch";
        item.quantity = 2;
        item.lineTotal = 118.0;
        testBill.items = java.util.Collections.singletonList(item);

        ShopSettingsDto s = new ShopSettingsDto();
        s.shopName = shopName != null ? shopName : "RetailPro Electricals";
        s.receiptFooter = "Thermal printer configured!";
        printReceiptAsync(context, deviceAddress, widthMm, testBill, s, cb);
    }

    public static byte[] buildReceiptBytes(int widthMm, BillDto bill, ShopSettingsDto shop) {
        int cols = widthMm >= 80 ? 48 : 32;
        String sep = repeat("-", cols) + "\n";
        StringBuilder sb = new StringBuilder();
        String shopName = (shop != null && shop.shopName != null) ? shop.shopName : "RetailPro Electricals";

        sb.append(center(shopName, cols)).append("\n");
        if (shop != null && shop.address != null && !shop.address.isEmpty()) {
            sb.append(center(shop.address, cols)).append("\n");
        }
        if (shop != null && shop.gstin != null && !shop.gstin.isEmpty()) {
            sb.append(center("GSTIN: " + shop.gstin, cols)).append("\n");
        }
        sb.append(sep);
        sb.append("Invoice: ").append(bill.invoiceNumber).append("\n");
        sb.append("Customer: ").append(bill.customerName != null ? bill.customerName : "Walk-in").append("\n");
        sb.append("Payment: ").append(bill.paymentMethod != null ? bill.paymentMethod : "CASH").append("\n");
        sb.append(sep);

        if (bill.items != null) {
            for (BillItemDto item : bill.items) {
                String name = item.productName != null ? item.productName : "Item";
                sb.append(name).append("\n");
                String left = "  " + item.quantity + " x Rs." + String.format(Locale.US, "%.2f", item.unitPrice);
                String right = "Rs." + String.format(Locale.US, "%.2f", item.lineTotal);
                sb.append(twoCol(left, right, cols)).append("\n");
            }
        }
        sb.append(sep);
        sb.append(twoCol("Subtotal:", "Rs." + String.format(Locale.US, "%.2f", bill.subtotal), cols)).append("\n");
        if (bill.discountAmount > 0) {
            sb.append(twoCol("Discount:", "-Rs." + String.format(Locale.US, "%.2f", bill.discountAmount), cols)).append("\n");
        }
        sb.append(twoCol("GST:", "Rs." + String.format(Locale.US, "%.2f", bill.gstAmount), cols)).append("\n");
        sb.append(twoCol("GRAND TOTAL:", "Rs." + String.format(Locale.US, "%.2f", bill.totalAmount), cols)).append("\n");
        sb.append(sep);
        if (shop != null && shop.receiptFooter != null && !shop.receiptFooter.isEmpty()) {
            sb.append(center(shop.receiptFooter, cols)).append("\n");
        }
        sb.append("\n\n\n");

        byte[] init = new byte[]{0x1B, 0x40};
        byte[] textBytes = sb.toString().getBytes(StandardCharsets.US_ASCII);
        byte[] cut = new byte[]{0x1D, 0x56, 0x41, 0x10};
        byte[] out = new byte[init.length + textBytes.length + cut.length];
        System.arraycopy(init, 0, out, 0, init.length);
        System.arraycopy(textBytes, 0, out, init.length, textBytes.length);
        System.arraycopy(cut, 0, out, init.length + textBytes.length, cut.length);
        return out;
    }

    private static String repeat(String s, int count) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < count; i++) b.append(s);
        return b.toString();
    }

    private static String center(String text, int cols) {
        if (text == null) return "";
        if (text.length() >= cols) return text.substring(0, cols);
        int pad = (cols - text.length()) / 2;
        return repeat(" ", pad) + text;
    }

    private static String twoCol(String left, String right, int cols) {
        int space = Math.max(1, cols - left.length() - right.length());
        return left + repeat(" ", space) + right;
    }
}
