package com.example.myapplication;

import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.BillItemDto;
import com.example.myapplication.data.model.LoginResponse;
import com.example.myapplication.data.model.ShopSettingsDto;
import com.example.myapplication.data.remote.ApiConfig;
import com.example.myapplication.data.remote.ApiErrorClassifier;
import com.example.myapplication.data.sync.ConnectionStatus;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.EscPosPrinterHelper;
import com.example.myapplication.util.Resource;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class RetailProUnitTest {
    @Test
    public void currencyFormattingUsesIndianGrouping() {
        assertEquals("₹1,23,456.78", CurrencyUtils.format(123456.78));
        assertEquals("₹0.00", CurrencyUtils.format(0));
    }

    @Test
    public void compactCurrencyFormatsLakhs() {
        assertEquals("₹2.50L", CurrencyUtils.formatCompact(250000.0));
    }

    @Test
    public void resourceWrapperStatesAreAccurate() {
        Resource<String> loading = Resource.loading(null);
        assertEquals(Resource.Status.LOADING, loading.status);

        Resource<String> success = Resource.success("INV-001");
        assertEquals(Resource.Status.SUCCESS, success.status);
        assertEquals("INV-001", success.data);

        Resource<String> err = Resource.error("Insufficient stock", null);
        assertEquals(Resource.Status.ERROR, err.status);
        assertEquals("Insufficient stock", err.message);
    }

    @Test
    public void escPosThermalReceiptFormats58And80Mm() {
        BillDto bill = new BillDto();
        bill.invoiceNumber = "ELE-20261207-1001";
        bill.customerName = "Ramesh";
        bill.paymentMethod = "UPI";
        bill.subtotal = 200.0;
        bill.gstAmount = 36.0;
        bill.totalAmount = 236.0;
        BillItemDto item = new BillItemDto();
        item.productName = "Havells 6A Switch";
        item.quantity = 4;
        item.unitPrice = 50.0;
        item.lineTotal = 236.0;
        bill.items = Collections.singletonList(item);

        ShopSettingsDto shop = new ShopSettingsDto();
        shop.shopName = "RetailPro Electricals";
        shop.gstin = "27AABCU9603R1ZM";

        byte[] r58 = EscPosPrinterHelper.buildReceiptBytes(58, bill, shop);
        String txt58 = new String(r58, StandardCharsets.US_ASCII);
        assertTrue(txt58.contains("RetailPro Electricals"));
        assertTrue(txt58.contains("ELE-20261207-1001"));
        assertTrue(txt58.contains("GRAND TOTAL:"));

        byte[] r80 = EscPosPrinterHelper.buildReceiptBytes(80, bill, shop);
        String txt80 = new String(r80, StandardCharsets.US_ASCII);
        assertTrue(txt80.contains("------------------------------------------------"));
    }

    @Test
    public void connectionStatusHeadlinesAreUserFriendlyAndUrlFree() {
        ConnectionStatus connected = new ConnectionStatus(ConnectionStatus.State.CONNECTED, 0, 1000L, null);
        assertEquals("Connected", connected.getHeadline());

        ConnectionStatus syncing = new ConnectionStatus(ConnectionStatus.State.SYNCHRONIZING, 2, 1000L, null);
        assertEquals("Synchronizing...", syncing.getHeadline());

        ConnectionStatus offline = new ConnectionStatus(ConnectionStatus.State.OFFLINE, 3, 1000L, null);
        assertEquals("Offline • 3 queued locally", offline.getHeadline());

        ConnectionStatus err = new ConnectionStatus(ConnectionStatus.State.CONNECTION_ERROR, 0, 1000L, "Cloud service unreachable");
        assertTrue(err.getHeadline().startsWith("Connection Error"));
        assertFalse(err.getHeadline().contains("http"));
        assertFalse(err.getHeadline().contains("127.0.0.1"));
    }

    @Test
    public void loginResponsePrefersAccessTokenAndApiConfigResolves() {
        LoginResponse lr = new LoginResponse();
        lr.token = "legacy-token";
        assertEquals("legacy-token", lr.getEffectiveAccessToken());
        lr.accessToken = "new-access-token";
        assertEquals("new-access-token", lr.getEffectiveAccessToken());

        String baseUrl = ApiConfig.getBaseUrl();
        assertNotNull(baseUrl);
        assertTrue(baseUrl.endsWith("/"));
    }

    @Test
    public void apiErrorClassifierHidesTechnicalDetailsAndDetectsTransientFailures() {
        assertTrue(ApiErrorClassifier.isServerUnavailableCode(500));
        assertTrue(ApiErrorClassifier.isServerUnavailableCode(502));
        assertTrue(ApiErrorClassifier.isServerUnavailableCode(503));
        assertFalse(ApiErrorClassifier.isServerUnavailableCode(401));
        assertFalse(ApiErrorClassifier.isServerUnavailableCode(409));

        assertEquals(ApiErrorClassifier.ErrorKind.AUTH_ERROR, ApiErrorClassifier.classifyHttpCode(401));
        assertEquals(ApiErrorClassifier.ErrorKind.CONFLICT, ApiErrorClassifier.classifyHttpCode(409));
        assertEquals(ApiErrorClassifier.ErrorKind.SERVER_UNAVAILABLE, ApiErrorClassifier.classifyHttpCode(503));

        String raw = ApiErrorClassifier.CONNECTION_UNAVAILABLE_PREFIX
                + ApiErrorClassifier.TITLE_CONNECTION_UNAVAILABLE
                + "\n" + ApiErrorClassifier.BODY_DATA_SAFE;
        assertTrue(ApiErrorClassifier.isConnectionUnavailableMessage(raw));
        String stripped = ApiErrorClassifier.stripPrefix(raw);
        assertTrue(stripped.contains("Connection temporarily unavailable"));
        assertTrue(stripped.contains("Your data is safe"));
        assertFalse(stripped.contains("http"));
        assertFalse(stripped.contains("SQL"));

        ConnectionStatus checking = new ConnectionStatus(ConnectionStatus.State.OFFLINE, 0, 0L, null, true);
        assertEquals("Checking connection...", checking.getHeadline());
    }
}
