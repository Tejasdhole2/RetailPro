package com.example.myapplication;

import android.content.Context;
import android.graphics.Bitmap;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.Espresso;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.espresso.action.ViewActions;
import androidx.test.espresso.assertion.ViewAssertions;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myapplication.data.remote.RetrofitClient;
import com.example.myapplication.ui.auth.LoginActivity;
import com.example.myapplication.util.SessionManager;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class RetailProUiTest {

    @Before
    public void resetSession() {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SessionManager sm = new SessionManager(ctx);
        sm.clearSession();
        RetrofitClient.reset();
    }

    private void waitForDisplayed(int viewId, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            try {
                Espresso.onView(ViewMatchers.withId(viewId))
                        .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));
                return;
            } catch (NoMatchingViewException | AssertionError e) {
                if (System.currentTimeMillis() >= deadline) {
                    throw e;
                }
                Thread.sleep(300);
            }
        }
    }

    private void captureScreen(String name) {
        try {
            Bitmap bmp = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
            if (bmp == null) return;
            Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
            File dir = new File(ctx.getExternalFilesDir(null), "retailpro_screens");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, name + ".png");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos);
            }
        } catch (Exception ignored) {}
    }

    @Test
    public void electricalShopFullWorkflowTest() throws InterruptedException {
        try (ActivityScenario<LoginActivity> ignored = ActivityScenario.launch(LoginActivity.class)) {
            waitForDisplayed(R.id.btnSignIn, 5000);
            captureScreen("01_login");

            Espresso.onView(ViewMatchers.withId(R.id.etUsername))
                    .perform(ViewActions.replaceText("admin"), ViewActions.closeSoftKeyboard());
            Espresso.onView(ViewMatchers.withId(R.id.etPassword))
                    .perform(ViewActions.replaceText("Admin@123"), ViewActions.closeSoftKeyboard());
            Espresso.onView(ViewMatchers.withId(R.id.btnSignIn))
                    .perform(ViewActions.click());

            // Dashboard (clean empty electrical state)
            waitForDisplayed(R.id.bottomNavigation, 15000);
            waitForDisplayed(R.id.tvTodaySales, 8000);
            Thread.sleep(800);
            captureScreen("02_dashboard");

            // Products: Add electrical product manually by name
            Espresso.onView(ViewMatchers.withId(R.id.nav_products)).perform(ViewActions.click());
            waitForDisplayed(R.id.fabAddProduct, 5000);
            Espresso.onView(ViewMatchers.withId(R.id.fabAddProduct)).perform(ViewActions.click());
            waitForDisplayed(R.id.etName, 5000);
            Espresso.onView(ViewMatchers.withId(R.id.etName))
                    .perform(ViewActions.replaceText("Havells 1.5sqmm Wire 90m"), ViewActions.closeSoftKeyboard());
            Espresso.onView(ViewMatchers.withId(R.id.etSellingPrice))
                    .perform(ViewActions.replaceText("1250"), ViewActions.closeSoftKeyboard());
            Espresso.onView(ViewMatchers.withId(R.id.etQuantity))
                    .perform(ViewActions.replaceText("25"), ViewActions.closeSoftKeyboard());
            Espresso.onView(ViewMatchers.withText("Save Product")).perform(ViewActions.click());
            Thread.sleep(1200);
            captureScreen("05_products");

            // Billing: Add by typing product name manually & complete bill
            Espresso.onView(ViewMatchers.withId(R.id.nav_billing)).perform(ViewActions.click());
            waitForDisplayed(R.id.btnScanBarcode, 5000);
            Espresso.onView(ViewMatchers.withId(R.id.etBarcodeInput))
                    .perform(ViewActions.replaceText("Havells"), ViewActions.closeSoftKeyboard());
            Espresso.onView(ViewMatchers.withId(R.id.btnLookupBarcode)).perform(ViewActions.click());
            waitForDisplayed(R.id.rvCart, 8000);
            Espresso.onView(ViewMatchers.withId(R.id.chipOnline))
                    .perform(ViewActions.scrollTo(), ViewActions.click());
            waitForDisplayed(R.id.layoutOnlinePayment, 3000);
            Thread.sleep(600);
            captureScreen("03_billing_cart");

            Espresso.onView(ViewMatchers.withId(R.id.btnGenerateBill))
                    .perform(ViewActions.scrollTo(), ViewActions.click());
            waitForDisplayed(R.id.tvInvoiceMeta, 10000);
            waitForDisplayed(R.id.action_delete_invoice, 3000);
            Thread.sleep(800);
            captureScreen("04_invoice");
            Espresso.pressBack();

            // Reports
            waitForDisplayed(R.id.bottomNavigation, 5000);
            Espresso.onView(ViewMatchers.withId(R.id.nav_reports)).perform(ViewActions.click());
            waitForDisplayed(R.id.barChartSales, 8000);
            Thread.sleep(800);
            captureScreen("06_reports");

            // More -> Inventory -> Settings
            Espresso.onView(ViewMatchers.withId(R.id.nav_more)).perform(ViewActions.click());
            waitForDisplayed(R.id.btnNavInventory, 5000);
            Thread.sleep(400);
            captureScreen("07_more_menu");

            Espresso.onView(ViewMatchers.withId(R.id.btnNavInventory)).perform(ViewActions.click());
            waitForDisplayed(R.id.rvInventory, 8000);
            Thread.sleep(800);
            captureScreen("08_inventory");
            Espresso.pressBack();

            waitForDisplayed(R.id.btnNavSettings, 5000);
            Espresso.onView(ViewMatchers.withId(R.id.btnNavSettings)).perform(ViewActions.click());
            waitForDisplayed(R.id.etShopName, 8000);
            Thread.sleep(600);
            captureScreen("09_settings");
        }
    }
}
