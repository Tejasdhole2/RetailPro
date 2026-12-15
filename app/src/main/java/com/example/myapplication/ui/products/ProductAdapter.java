package com.example.myapplication.ui.products;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.R;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.databinding.ItemProductBinding;
import com.example.myapplication.util.CurrencyUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class ProductAdapter extends RecyclerView.Adapter<ProductAdapter.VH> {
    public interface ProductListener {
        void onViewBarcode(ProductDto product);
        void onEdit(ProductDto product);
        void onDelete(ProductDto product);
        void onQuickAddStock(ProductDto product);
    }

    private final List<ProductDto> items = new ArrayList<>();
    private final ProductListener listener;
    private final boolean isAdmin;

    public ProductAdapter(boolean isAdmin, ProductListener listener) {
        this.isAdmin = isAdmin;
        this.listener = listener;
    }

    public void submitList(List<ProductDto> list) {
        final List<ProductDto> next = list != null ? new ArrayList<>(list) : new ArrayList<>();
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return items.size();
            }

            @Override
            public int getNewListSize() {
                return next.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPos, int newPos) {
                return items.get(oldPos).id == next.get(newPos).id;
            }

            @Override
            public boolean areContentsTheSame(int oldPos, int newPos) {
                ProductDto o = items.get(oldPos);
                ProductDto n = next.get(newPos);
                return o.quantity == n.quantity
                        && Double.compare(o.sellingPrice, n.sellingPrice) == 0
                        && Double.compare(o.purchasePrice, n.purchasePrice) == 0
                        && o.lowStockThreshold == n.lowStockThreshold
                        && Objects.equals(o.name, n.name)
                        && Objects.equals(o.barcode, n.barcode)
                        && Objects.equals(o.imageUrl, n.imageUrl)
                        && Objects.equals(o.updatedAt, n.updatedAt);
            }
        });
        items.clear();
        items.addAll(next);
        diff.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemProductBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        ProductDto p = items.get(position);
        holder.binding.tvProductName.setText(p.name);
        com.example.myapplication.util.ImageLoader.loadProductImage(
                holder.itemView.getContext(),
                holder.binding.ivProductThumb,
                p.imageUrl
        );
        holder.binding.ivProductThumb.setImageTintList(
                (p.imageUrl == null || p.imageUrl.trim().isEmpty())
                        ? android.content.res.ColorStateList.valueOf(holder.itemView.getContext().getColor(R.color.rp_primary))
                        : null
        );
        StringBuilder meta = new StringBuilder();
        if (p.brand != null && !p.brand.isEmpty()) meta.append(p.brand).append("  •  ");
        meta.append("Barcode: ").append(p.barcode);
        if (p.categoryName != null) meta.append("  •  ").append(p.categoryName);
        if ((p.voltage != null && !p.voltage.isEmpty()) || (p.wattage != null && !p.wattage.isEmpty()) || p.warrantyMonths > 0) {
            meta.append("\n");
            if (p.voltage != null && !p.voltage.isEmpty()) meta.append(p.voltage).append("  ");
            if (p.wattage != null && !p.wattage.isEmpty()) meta.append(p.wattage).append("  ");
            if (p.warrantyMonths > 0) meta.append("•  Warranty: ").append(p.warrantyMonths).append("m");
        }
        meta.append("\nCost: ").append(CurrencyUtils.format(p.purchasePrice))
                .append("  •  GST: ").append((int) p.gstPercent).append("%");
        holder.binding.tvProductMeta.setText(meta.toString());
        holder.binding.tvProductPrice.setText(CurrencyUtils.format(p.sellingPrice) + " / " + (p.unit != null ? p.unit : "pcs"));

        if (p.quantity <= 0) {
            holder.binding.tvStockBadge.setText("OUT OF STOCK (0)");
            holder.binding.tvStockBadge.setBackgroundResource(R.drawable.bg_badge_error);
            holder.binding.tvStockBadge.setTextColor(holder.itemView.getContext().getColor(R.color.rp_error));
        } else if (p.quantity <= p.lowStockThreshold) {
            holder.binding.tvStockBadge.setText("LOW: " + p.quantity);
            holder.binding.tvStockBadge.setBackgroundResource(R.drawable.bg_badge_warning);
            holder.binding.tvStockBadge.setTextColor(holder.itemView.getContext().getColor(R.color.rp_warning));
        } else {
            holder.binding.tvStockBadge.setText("IN STOCK: " + p.quantity);
            holder.binding.tvStockBadge.setBackgroundResource(R.drawable.bg_badge_success);
            holder.binding.tvStockBadge.setTextColor(holder.itemView.getContext().getColor(R.color.rp_success));
        }

        holder.binding.btnViewBarcode.setOnClickListener(v -> listener.onViewBarcode(p));
        holder.binding.btnEditProduct.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        holder.binding.btnDeleteProduct.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        holder.binding.btnEditProduct.setOnClickListener(v -> listener.onEdit(p));
        holder.binding.btnDeleteProduct.setOnClickListener(v -> listener.onDelete(p));
        if (isAdmin) {
            holder.binding.tvStockBadge.setOnClickListener(v -> listener.onQuickAddStock(p));
        } else {
            holder.binding.tvStockBadge.setOnClickListener(null);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemProductBinding binding;
        VH(ItemProductBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
