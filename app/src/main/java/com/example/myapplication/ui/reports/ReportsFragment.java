package com.example.myapplication.ui.reports;

import android.app.DatePickerDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.example.myapplication.R;
import com.example.myapplication.data.model.ProductAnalyticsDto;
import com.example.myapplication.data.model.SalesAnalyticsDto;
import com.example.myapplication.databinding.FragmentReportsBinding;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.InvoicePdfHelper;
import com.example.myapplication.util.Resource;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class ReportsFragment extends Fragment {
    private FragmentReportsBinding binding;
    private ReportsViewModel viewModel;
    private String period = "daily";
    private String startDate = "";
    private String endDate = "";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentReportsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(ReportsViewModel.class);

        binding.swipeReports.setOnRefreshListener(this::loadAll);
        binding.chipGroupPeriod.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.contains(R.id.chipWeekly)) period = "weekly";
            else if (ids.contains(R.id.chipMonthly)) period = "monthly";
            else if (ids.contains(R.id.chipYearly)) period = "yearly";
            else period = "daily";
            loadAll();
        });

        binding.btnStartDate.setOnClickListener(v -> pickDate(true));
        binding.btnEndDate.setOnClickListener(v -> pickDate(false));
        binding.btnClearDates.setOnClickListener(v -> {
            startDate = "";
            endDate = "";
            binding.btnStartDate.setText("From Date");
            binding.btnEndDate.setText("To Date");
            loadAll();
        });

        binding.btnExportCsv.setOnClickListener(v -> downloadAndShare("csv", "text/csv", "retailpro_sales.csv"));
        binding.btnExportPdf.setOnClickListener(v -> downloadAndShare("pdf", "application/pdf", "retailpro_sales.pdf"));

        loadAll();
    }

    private void pickDate(boolean isStart) {
        Calendar cal = Calendar.getInstance();
        new DatePickerDialog(requireContext(), (dp, y, m, d) -> {
            String formatted = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
            if (isStart) {
                startDate = formatted;
                binding.btnStartDate.setText(formatted);
            } else {
                endDate = formatted;
                binding.btnEndDate.setText(formatted);
            }
            loadAll();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void loadAll() {
        viewModel.loadSales(period, startDate, endDate).observe(getViewLifecycleOwner(), res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeReports.setRefreshing(true);
            } else {
                binding.swipeReports.setRefreshing(false);
                if (res.status == Resource.Status.SUCCESS && res.data != null) {
                    renderSales(res.data);
                } else if (res.message != null) {
                    Toast.makeText(requireContext(), res.message, Toast.LENGTH_SHORT).show();
                }
            }
        });

        viewModel.loadProfit(startDate, endDate).observe(getViewLifecycleOwner(), res -> {
            if (res != null && res.status == Resource.Status.SUCCESS && res.data != null) {
                binding.tvReportProfit.setText(CurrencyUtils.format(res.data.netProfitAfterExpenses));
                binding.tvReportMargin.setText(res.data.profitMarginPercent + "% gross  •  Exp: "
                        + CurrencyUtils.formatCompact(res.data.totalExpenses)
                        + "  •  Ret: " + CurrencyUtils.formatCompact(res.data.totalReturnsRefund));
            }
        });

        viewModel.loadProducts(startDate, endDate).observe(getViewLifecycleOwner(), res -> {
            if (res != null && res.status == Resource.Status.SUCCESS && res.data != null) {
                renderProductInsights(res.data);
            }
        });

        viewModel.loadSummary(startDate, endDate).observe(getViewLifecycleOwner(), res -> {
            if (res != null && res.status == Resource.Status.SUCCESS && res.data != null) {
                renderBusinessSummary(res.data);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private void renderBusinessSummary(java.util.Map<String, Object> data) {
        if (binding == null) return;
        StringBuilder sb = new StringBuilder();
        java.util.Map<String, Object> gst = (java.util.Map<String, Object>) data.get("gst_summary");
        java.util.Map<String, Object> pur = (java.util.Map<String, Object>) data.get("purchase_summary");
        java.util.Map<String, Object> exp = (java.util.Map<String, Object>) data.get("expense_summary");
        java.util.Map<String, Object> stk = (java.util.Map<String, Object>) data.get("stock_summary");
        java.util.List<java.util.Map<String, Object>> custs =
                (java.util.List<java.util.Map<String, Object>>) data.get("top_customers");

        if (gst != null) {
            sb.append("GST Summary:\n  Taxable Sales: ")
                    .append(CurrencyUtils.format(numOf(gst.get("taxable_sales"))))
                    .append("  •  GST Collected: ")
                    .append(CurrencyUtils.format(numOf(gst.get("gst_collected")))).append("\n\n");
        }
        if (pur != null) {
            sb.append("Purchases: ").append((int) numOf(pur.get("purchase_orders")))
                    .append(" orders  •  Total: ")
                    .append(CurrencyUtils.format(numOf(pur.get("total_purchases")))).append("\n");
        }
        if (exp != null) {
            sb.append("Expenses: ").append(CurrencyUtils.format(numOf(exp.get("total_expenses")))).append("\n");
        }
        if (stk != null) {
            sb.append("Low Stock: ").append((int) numOf(stk.get("low_stock_count")))
                    .append("  •  Out of Stock: ").append((int) numOf(stk.get("out_of_stock_count"))).append("\n\n");
        }
        if (custs != null && !custs.isEmpty()) {
            sb.append("Top Customers:\n");
            for (java.util.Map<String, Object> c : custs) {
                sb.append("• ").append(c.get("name")).append(" — ")
                        .append(CurrencyUtils.format(numOf(c.get("total_purchases"))))
                        .append(numOf(c.get("outstanding")) > 0
                                ? " (Due: " + CurrencyUtils.format(numOf(c.get("outstanding"))) + ")" : "")
                        .append("\n");
            }
        }
        binding.tvBusinessReportSummary.setText(sb.toString().trim());
    }

    private double numOf(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0.0;
    }

    private void renderSales(SalesAnalyticsDto s) {
        binding.tvReportRevenue.setText(CurrencyUtils.format(s.totalRevenue));
        binding.tvReportBillCount.setText(s.billCount + " bills • GST " + CurrencyUtils.format(s.totalGst));

        // Bar chart
        if (s.series == null || s.series.isEmpty()) {
            binding.barChartSales.clear();
            binding.barChartSales.setNoDataText("No sales yet. Create your first bill to see trends.");
            binding.barChartSales.invalidate();
        } else {
            List<BarEntry> entries = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < s.series.size(); i++) {
                entries.add(new BarEntry(i, (float) s.series.get(i).revenue));
                labels.add(s.series.get(i).label);
            }
            BarDataSet set = new BarDataSet(entries, "Revenue (₹)");
            set.setColor(requireContext().getColor(R.color.rp_primary));
            set.setValueTextSize(11f);

            BarData barData = new BarData(set);
            binding.barChartSales.setData(barData);
            binding.barChartSales.getDescription().setEnabled(false);
            XAxis xAxis = binding.barChartSales.getXAxis();
            xAxis.setValueFormatter(new IndexAxisValueFormatter(labels));
            xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
            xAxis.setGranularity(1f);
            binding.barChartSales.invalidate();
        }

        // Pie chart
        List<PieEntry> pieEntries = new ArrayList<>();
        if (s.paymentBreakdown != null) {
            for (SalesAnalyticsDto.PaymentSlice ps : s.paymentBreakdown) {
                if (ps.amount > 0) pieEntries.add(new PieEntry((float) ps.amount, ps.method));
            }
        }
        if (pieEntries.isEmpty()) {
            binding.pieChartPayments.clear();
            binding.pieChartPayments.setNoDataText("No payment records yet.");
            binding.pieChartPayments.invalidate();
        } else {
            PieDataSet pieSet = new PieDataSet(pieEntries, "");
            pieSet.setColors(
                    requireContext().getColor(R.color.rp_primary),
                    requireContext().getColor(R.color.rp_secondary),
                    Color.parseColor("#F59E0B"),
                    Color.parseColor("#6366F1")
            );
            pieSet.setValueTextColor(Color.WHITE);
            pieSet.setValueTextSize(12f);
            binding.pieChartPayments.setData(new PieData(pieSet));
            binding.pieChartPayments.getDescription().setEnabled(false);
            binding.pieChartPayments.setCenterText(s.billCount + "\nBills");
            binding.pieChartPayments.invalidate();
        }
    }

    private void renderProductInsights(ProductAnalyticsDto p) {
        StringBuilder sb = new StringBuilder();
        if (p.inventoryValuation != null) {
            sb.append("Stock Cost Value: ").append(CurrencyUtils.format(p.inventoryValuation.totalCostValue)).append("\n");
            sb.append("Stock Retail Value: ").append(CurrencyUtils.format(p.inventoryValuation.totalRetailValue)).append("\n");
            sb.append("Potential Profit: ").append(CurrencyUtils.format(p.inventoryValuation.potentialProfit)).append("\n\n");
        }
        sb.append("Top Selling:\n");
        if (p.bestSelling != null && !p.bestSelling.isEmpty()) {
            for (int i = 0; i < Math.min(5, p.bestSelling.size()); i++) {
                ProductAnalyticsDto.ProductStat st = p.bestSelling.get(i);
                sb.append("• ").append(st.name).append(" (").append(st.unitsSold).append(" sold)\n");
            }
        } else {
            sb.append("• No sales yet\n");
        }
        sb.append("\nSlow Moving:\n");
        if (p.slowMoving != null && !p.slowMoving.isEmpty()) {
            for (int i = 0; i < Math.min(5, p.slowMoving.size()); i++) {
                ProductAnalyticsDto.ProductStat st = p.slowMoving.get(i);
                sb.append("• ").append(st.name).append(" (").append(st.unitsSold).append(" sold, stock ").append(st.stock).append(")\n");
            }
        }
        binding.tvProductInsights.setText(sb.toString().trim());
    }

    private void downloadAndShare(String format, String mimeType, String filename) {
        viewModel.exportReport(format, startDate, endDate).observe(getViewLifecycleOwner(), res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            if (res.status == Resource.Status.SUCCESS && res.data != null) {
                try {
                    File dir = new File(requireContext().getCacheDir(), "exports");
                    if (!dir.exists()) dir.mkdirs();
                    File out = new File(dir, filename);
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        fos.write(res.data);
                    }
                    InvoicePdfHelper.shareFile(requireContext(), out, mimeType, "Share Sales Report");
                } catch (Exception e) {
                    Toast.makeText(requireContext(), "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            } else if (res.message != null) {
                Toast.makeText(requireContext(), res.message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
