package com.example.myapplication.ui.operations;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.R;
import com.example.myapplication.data.model.AuditLogDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityOperationsListBinding;
import com.example.myapplication.databinding.ItemPersonCardBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AuditLogsActivity extends BaseActivity {
    private ActivityOperationsListBinding binding;
    private RetailRepository repo;
    private final List<AuditLogDto> logs = new ArrayList<>();
    private AuditAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOperationsListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setTitle("Activity History");
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.layoutTopControls.setVisibility(View.GONE);
        binding.fabAdd.setVisibility(View.GONE);

        repo = new RetailRepository(this);
        adapter = new AuditAdapter();
        binding.rvItems.setLayoutManager(new LinearLayoutManager(this));
        binding.rvItems.setAdapter(adapter);
        binding.swipeRefresh.setOnRefreshListener(this::loadLogs);
        loadLogs();
    }

    private void loadLogs() {
        repo.getAuditLogs().observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeRefresh.setRefreshing(true);
            } else {
                binding.swipeRefresh.setRefreshing(false);
                if (res.status == Resource.Status.SUCCESS && res.data != null) {
                    logs.clear();
                    logs.addAll(res.data);
                    adapter.notifyDataSetChanged();
                    binding.tvEmpty.setVisibility(logs.isEmpty() ? View.VISIBLE : View.GONE);
                }
            }
        });
    }

    class AuditAdapter extends RecyclerView.Adapter<AuditAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemPersonCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            AuditLogDto a = logs.get(position);
            h.b.tvPersonName.setText(a.action + (a.entityType != null ? " (" + a.entityType.toUpperCase(Locale.ROOT) + ")" : ""));
            String ts = (a.createdAt != null && a.createdAt.length() >= 19)
                    ? a.createdAt.substring(0, 19).replace("T", " ") : "";
            h.b.tvPersonMeta.setText(
                    (a.details != null ? a.details : "")
                            + "\nBy: " + (a.userName != null ? a.userName : "System")
                            + "  •  " + ts
            );
            h.b.btnEditPerson.setVisibility(View.GONE);
            h.b.btnDeletePerson.setVisibility(View.GONE);
        }

        @Override
        public int getItemCount() {
            return logs.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final ItemPersonCardBinding b;
            VH(ItemPersonCardBinding b) { super(b.getRoot()); this.b = b; }
        }
    }
}
