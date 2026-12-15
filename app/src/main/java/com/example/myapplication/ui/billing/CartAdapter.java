package com.example.myapplication.ui.billing;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.databinding.ItemCartBinding;
import com.example.myapplication.util.CurrencyUtils;
import java.util.ArrayList;
import java.util.List;

public class CartAdapter extends RecyclerView.Adapter<CartAdapter.CartViewHolder> {
    public interface CartActionListener {
        void onIncrease(int productId);
        void onDecrease(int productId);
        void onRemove(int productId);
    }

    private final List<BillingViewModel.CartItem> items = new ArrayList<>();
    private final CartActionListener listener;

    public CartAdapter(CartActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<BillingViewModel.CartItem> list) {
        final List<BillingViewModel.CartItem> next = list != null ? new ArrayList<>(list) : new ArrayList<>();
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
                return items.get(oldPos).product.id == next.get(newPos).product.id;
            }

            @Override
            public boolean areContentsTheSame(int oldPos, int newPos) {
                BillingViewModel.CartItem o = items.get(oldPos);
                BillingViewModel.CartItem n = next.get(newPos);
                return o.quantity == n.quantity
                        && Double.compare(o.product.sellingPrice, n.product.sellingPrice) == 0
                        && o.product.quantity == n.product.quantity;
            }
        });
        items.clear();
        items.addAll(next);
        diff.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public CartViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemCartBinding binding = ItemCartBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new CartViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull CartViewHolder holder, int position) {
        BillingViewModel.CartItem item = items.get(position);
        holder.binding.tvItemName.setText(item.product.name);
        com.example.myapplication.util.ImageLoader.loadProductImage(
                holder.itemView.getContext(),
                holder.binding.ivCartThumb,
                item.product.imageUrl
        );
        holder.binding.ivCartThumb.setImageTintList(
                (item.product.imageUrl == null || item.product.imageUrl.trim().isEmpty())
                        ? android.content.res.ColorStateList.valueOf(
                                holder.itemView.getContext().getColor(com.example.myapplication.R.color.rp_primary))
                        : null
        );
        holder.binding.tvItemMeta.setText(
                CurrencyUtils.format(item.product.sellingPrice)
                        + "  •  GST " + (int) item.product.gstPercent + "%"
                        + "  •  Stock: " + item.product.quantity
        );
        holder.binding.tvQty.setText(String.valueOf(item.quantity));
        double lineSub = item.product.sellingPrice * item.quantity;
        holder.binding.tvLineTotal.setText(CurrencyUtils.format(lineSub));

        holder.binding.btnQtyPlus.setOnClickListener(v -> listener.onIncrease(item.product.id));
        holder.binding.btnQtyMinus.setOnClickListener(v -> listener.onDecrease(item.product.id));
        holder.binding.btnRemoveItem.setOnClickListener(v -> listener.onRemove(item.product.id));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class CartViewHolder extends RecyclerView.ViewHolder {
        final ItemCartBinding binding;

        CartViewHolder(ItemCartBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
