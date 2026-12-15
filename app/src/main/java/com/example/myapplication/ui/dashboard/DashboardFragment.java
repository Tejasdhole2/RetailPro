package com.example.myapplication.ui.dashboard;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.example.myapplication.MainActivity;
import com.example.myapplication.R;
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.DashboardDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.model.SalesAnalyticsDto;
import com.example.myapplication.data.sync.ConnectionStatus;
import com.example.myapplication.data.sync.ConnectionStatusManager;
import com.example.myapplication.databinding.FragmentDashboardBinding;
import com.example.myapplication.ui.billing.BarcodeScannerActivity;
import com.example.myapplication.ui.billing.BillsHistoryActivity;
import com.example.myapplication.ui.billing.InvoiceActivity;
import com.example.myapplication.ui.customers.CustomersActivity;
import com.example.myapplication.ui.inventory.InventoryActivity;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.NetworkUtils;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DashboardFragment extends Fragment {
    private FragmentDashboardBinding binding;
    private DashboardViewModel viewModel;
    private DashboardDto latestDashboard;
    private SessionManager sessionManager;
    private boolean showMonthlyChart = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentDashboardBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(DashboardViewModel.class);
        sessionManager = new SessionManager(requireContext());

        binding.tvDashShopName.setText(sessionManager.getShopName());
        binding.tvDashDate.setText(new SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(new Date()));

        binding.swipeRefresh.setOnRefreshListener(this::refresh);
        binding.btnDashProfile.setOnClickListener(v -> navigateTab(R.id.nav_more));
        binding.btnDashNotifications.setOnClickListener(v -> showNotificationsDialog());
        binding.tvSyncBanner.setOnClickListener(v -> syncPendingNow());
        ConnectionStatusManager.getInstance().getStatus().observe(getViewLifecycleOwner(), this::renderConnectionBanner);

        binding.btnQuickNewBill.setOnClickListener(v -> navigateTab(R.id.nav_billing));
        binding.btnQuickScan.setOnClickListener(v -> {
            navigateTab(R.id.nav_billing);
            startActivity(new Intent(requireContext(), BarcodeScannerActivity.class));
        });
        binding.btnQuickAddProduct.setOnClickListener(v -> navigateTab(R.id.nav_products));
        binding.btnQuickInventory.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), InventoryActivity.class)));
        binding.btnQuickCustomers.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), CustomersActivity.class)));
        binding.btnQuickReports.setOnClickListener(v -> navigateTab(R.id.nav_reports));

        binding.cardLowStock.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), InventoryActivity.class)));
        binding.cardOutstanding.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), CustomersActivity.class)));
        binding.btnViewAllBills.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), BillsHistoryActivity.class)));

        binding.chipGroupDashChart.setOnCheckedStateChangeListener((g, ids) -> {
            showMonthlyChart = ids.contains(R.id.chipDashMonthly);
            if (latestDashboard != null) renderChart(latestDashboard);
        });

        refresh();
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private void navigateTab(int tabId) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).navigateToTab(tabId);
        }
    }

    private void refresh() {
        ConnectionStatusManager.getInstance().checkHealthAsync(requireContext());
        viewModel.getPendingBillsCount().observe(getViewLifecycleOwner(), count ->
                ConnectionStatusManager.getInstance().refreshPendingCountAsync(requireContext()));

        viewModel.loadDashboard().observe(getViewLifecycleOwner(), res -> {
            if (res == null || binding == null) return;
            if (res.status == Resource.Status.LOADING) {
                if (latestDashboard == null) {
                    binding.layoutDashboardSkeleton.setVisibility(View.VISIBLE);
                }
                binding.swipeRefresh.setRefreshing(true);
            } else if (res.status == Resource.Status.SUCCESS && res.data != null) {
                binding.layoutDashboardSkeleton.setVisibility(View.GONE);
                binding.swipeRefresh.setRefreshing(false);
                binding.tvErrorBanner.setVisibility(View.GONE);
                latestDashboard = res.data;
                bindDashboard(res.data);
            } else {
                binding.layoutDashboardSkeleton.setVisibility(View.GONE);
                binding.swipeRefresh.setRefreshing(false);
                String msg = com.example.myapplication.data.remote.ApiErrorClassifier.stripPrefix(res.message);
                binding.tvErrorBanner.setText(msg != null && !msg.isEmpty()
                        ? msg
                        : "Connection temporarily unavailable\nYour data is safe. Offline billing & cached catalog remain available.");
                binding.tvErrorBanner.setVisibility(View.VISIBLE);
            }
        });
    }

    private void renderConnectionBanner(ConnectionStatus status) {
        if (binding == null || status == null) return;
        switch (status.state) {
            case SYNCHRONIZING:
                binding.tvSyncBanner.setBackgroundResource(R.drawable.bg_badge_amber);
                binding.tvSyncBanner.setTextColor(requireContext().getColor(R.color.rp_warning));
                binding.tvSyncBanner.setText("Synchronizing with cloud...");
                break;
            case OFFLINE:
                binding.tvSyncBanner.setBackgroundResource(R.drawable.bg_badge_error);
                binding.tvSyncBanner.setTextColor(requireContext().getColor(R.color.rp_error));
                binding.tvSyncBanner.setText(status.pendingCount > 0
                        ? "Offline • " + status.pendingCount + " pending record(s) saved locally"
                        : "Offline • Cached catalog active");
                break;
            case CONNECTION_ERROR:
                binding.tvSyncBanner.setBackgroundResource(R.drawable.bg_badge_error);
                binding.tvSyncBanner.setTextColor(requireContext().getColor(R.color.rp_error));
                binding.tvSyncBanner.setText(status.pendingCount > 0
                        ? "Connection Error • " + status.pendingCount + " pending • Tap to Retry"
                        : "Connection Error • Tap to Retry");
                break;
            case CONNECTED:
            default:
                if (status.pendingCount > 0) {
                    binding.tvSyncBanner.setBackgroundResource(R.drawable.bg_badge_amber);
                    binding.tvSyncBanner.setTextColor(requireContext().getColor(R.color.rp_warning));
                    binding.tvSyncBanner.setText("Connected • " + status.pendingCount + " pending • Tap to Sync");
                } else {
                    binding.tvSyncBanner.setBackgroundResource(R.drawable.bg_badge_success);
                    binding.tvSyncBanner.setTextColor(requireContext().getColor(R.color.rp_success));
                    binding.tvSyncBanner.setText("Connected • All records synced");
                }
                break;
        }
    }

    private void syncPendingNow() {
        viewModel.syncPendingBills().observe(getViewLifecycleOwner(), res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            String msg = res.data != null ? res.data : res.message;
            Toast.makeText(requireContext(), msg != null ? msg : "Sync finished", Toast.LENGTH_SHORT).show();
            refresh();
        });
    }

    private void showNotificationsDialog() {
        if (latestDashboard == null) {
            Toast.makeText(requireContext(), "Refreshing shop alerts...", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Low-stock items: ").append(latestDashboard.lowStockCount).append("\n");
        sb.append("Expiring warranties (next 30 days): ").append(latestDashboard.expiringWarrantiesCount).append("\n");
        sb.append("Outstanding customer dues: ").append(CurrencyUtils.format(latestDashboard.outstandingPayments)).append("\n");
        if (latestDashboard.lowStockAlerts != null && !latestDashboard.lowStockAlerts.isEmpty()) {
            sb.append("\nItems needing restock:\n");
            for (ProductDto p : latestDashboard.lowStockAlerts) {
                sb.append("• ").append(p.name).append(" (").append(p.quantity).append(" left)\n");
            }
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("Shop Alerts")
                .setMessage(sb.toString())
                .setPositiveButton("Open Inventory", (d, w) ->
                        startActivity(new Intent(requireContext(), InventoryActivity.class)))
                .setNegativeButton("Close", null)
                .show();
    }

    private void bindDashboard(DashboardDto d) {
        if (d.shopName != null && !d.shopName.isEmpty()) {
            binding.tvDashShopName.setText(d.shopName);
            sessionManager.setShopName(d.shopName);
        }
        binding.tvTodaySales.setText(CurrencyUtils.format(d.todaySales));
        binding.tvTodayBills.setText(d.todayBillsCount + " bills today");
        binding.tvTotalRevenue.setText("Rev: " + CurrencyUtils.formatCompact(d.totalRevenue)
                + " • Profit: " + CurrencyUtils.formatCompact(d.totalProfit));
        binding.tvTodayProfit.setText(CurrencyUtils.format(d.todayProfit));
        binding.tvTotalBills.setText(d.totalBillsCount + " total bills");
        binding.tvOutstandingPayments.setText(CurrencyUtils.format(d.outstandingPayments));
        binding.tvTotalProducts.setText(d.totalProducts + " Products");
        binding.tvAvailableStock.setText(d.availableStock + " units in stock");
        binding.tvLowStockCount.setText(d.lowStockCount + " Low / " + d.outOfStockCount + " Out");
        binding.tvWarrantyAlerts.setText(d.expiringWarrantiesCount + " expiring warranties");

        renderChart(d);

        binding.layoutLowStockItems.removeAllViews();
        if (d.lowStockAlerts != null && !d.lowStockAlerts.isEmpty()) {
            binding.cardLowStockList.setVisibility(View.VISIBLE);
            for (ProductDto p : d.lowStockAlerts) {
                TextView row = buildRowText(
                        p.name + "  —  " + (p.quantity == 0 ? "OUT OF STOCK" : p.quantity + " " + p.unit + " left"),
                        p.quantity == 0 ? R.color.rp_error : R.color.rp_warning
                );
                binding.layoutLowStockItems.addView(row);
            }
        } else {
            binding.cardLowStockList.setVisibility(View.GONE);
        }

        binding.layoutBestSellers.removeAllViews();
        if (d.bestSellingProducts != null && !d.bestSellingProducts.isEmpty()) {
            for (DashboardDto.BestSeller bs : d.bestSellingProducts) {
                TextView row = buildRowText(
                        bs.productName + "  (" + bs.unitsSold + " sold)  •  " + CurrencyUtils.format(bs.revenue),
                        R.color.rp_text_primary
                );
                binding.layoutBestSellers.addView(row);
            }
        } else {
            binding.layoutBestSellers.addView(buildRowText("No sales recorded yet. Create your first bill!", R.color.rp_text_secondary));
        }

        binding.layoutRecentBills.removeAllViews();
        if (d.recentTransactions != null && !d.recentTransactions.isEmpty()) {
            for (BillDto b : d.recentTransactions) {
                String statusTag = ("PAID".equalsIgnoreCase(b.paymentStatus)) ? "" : " [" + b.paymentStatus + "]";
                TextView row = buildRowText(
                        b.invoiceNumber + "  •  " + b.customerName + "  •  " + CurrencyUtils.format(b.totalAmount) + statusTag,
                        R.color.rp_primary
                );
                row.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
                row.setOnClickListener(v -> {
                    Intent intent = new Intent(requireContext(), InvoiceActivity.class);
                    intent.putExtra(InvoiceActivity.EXTRA_BILL_ID, b.id);
                    startActivity(intent);
                });
                binding.layoutRecentBills.addView(row);
            }
        } else {
            binding.layoutRecentBills.addView(buildRowText("No recent bills yet.", R.color.rp_text_secondary));
        }
    }

    private void renderChart(DashboardDto d) {
        List<SalesAnalyticsDto.SeriesPoint> pts = showMonthlyChart ? d.monthlySeries : d.weeklySeries;
        if (pts == null || pts.isEmpty()) {
            binding.chartDashboardSales.clear();
            binding.chartDashboardSales.setNoDataText("No sales data yet");
            return;
        }
        List<BarEntry> entries = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < pts.size(); i++) {
            entries.add(new BarEntry(i, (float) pts.get(i).revenue));
            labels.add(pts.get(i).label);
        }
        BarDataSet ds = new BarDataSet(entries, showMonthlyChart ? "Monthly Sales (₹)" : "Last 7 Days (₹)");
        ds.setColor(requireContext().getColor(R.color.rp_primary));
        ds.setValueTextSize(10f);
        ds.setValueTextColor(requireContext().getColor(R.color.rp_text_primary));

        BarData barData = new BarData(ds);
        barData.setBarWidth(0.55f);
        binding.chartDashboardSales.setData(barData);
        binding.chartDashboardSales.getDescription().setEnabled(false);
        binding.chartDashboardSales.getAxisRight().setEnabled(false);
        XAxis xAxis = binding.chartDashboardSales.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setValueFormatter(new IndexAxisValueFormatter(labels));
        xAxis.setGranularity(1f);
        xAxis.setTextColor(requireContext().getColor(R.color.rp_text_secondary));
        binding.chartDashboardSales.invalidate();
    }

    private TextView buildRowText(String text, int colorRes) {
        TextView tv = new TextView(requireContext());
        tv.setText(text);
        tv.setTextSize(15f);
        tv.setTextColor(requireContext().getColor(colorRes));
        int padV = (int) (8 * getResources().getDisplayMetrics().density);
        tv.setPadding(0, padV, 0, padV);
        tv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
