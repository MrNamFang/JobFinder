package com.example.jobfinder.activity;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.jobfinder.R;
import com.example.jobfinder.adapter.ApplicationAdapter;
import com.example.jobfinder.model.Application;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

public class MyApplicationsActivity extends AppCompatActivity {

    private static final String ALL_COMPANIES = "Tất cả công ty";
    private static final String ALL_STATUS = "Tất cả trạng thái";

    // Giá trị status tương ứng với các mục Spinner (bỏ mục "Tất cả" ở đầu)
    private static final String[] STATUS_VALUES = {
            Application.STATUS_PENDING,
            Application.STATUS_REVIEWED,
            Application.STATUS_ACCEPTED,
            Application.STATUS_REJECTED
    };

    private RecyclerView recyclerViewApplications;
    private TextView tvEmptyApplications;
    private Spinner spinnerCompanyFilter, spinnerStatusFilter;
    private ApplicationAdapter applicationAdapter;

    private final List<Application> allApplications = new ArrayList<>();  // toàn bộ đơn
    private final List<Application> applicationList = new ArrayList<>();  // đơn sau khi lọc

    private FirebaseFirestore db;
    private FirebaseAuth mAuth;
    private String currentUid;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_applications);

        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();
        currentUid = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : null;

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        recyclerViewApplications = findViewById(R.id.recyclerViewApplications);
        tvEmptyApplications = findViewById(R.id.tvEmptyApplications);
        spinnerCompanyFilter = findViewById(R.id.spinnerCompanyFilter);
        spinnerStatusFilter = findViewById(R.id.spinnerStatusFilter);
        recyclerViewApplications.setLayoutManager(new LinearLayoutManager(this));

        applicationAdapter = new ApplicationAdapter(applicationList, this::showCancelDialog);
        recyclerViewApplications.setAdapter(applicationAdapter);

        setupStatusSpinner();
        setupCompanySpinner(new ArrayList<>(), null);

        AdapterView.OnItemSelectedListener filterListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                applyFilter();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        };
        spinnerCompanyFilter.setOnItemSelectedListener(filterListener);
        spinnerStatusFilter.setOnItemSelectedListener(filterListener);

        loadApplications();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Load lại để thấy trạng thái mới nếu nhà tuyển dụng vừa duyệt/từ chối
        loadApplications();
    }

    private void setupStatusSpinner() {
        List<String> labels = new ArrayList<>();
        labels.add(ALL_STATUS);
        for (String s : STATUS_VALUES) labels.add(Application.label(s));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, labels);
        spinnerStatusFilter.setAdapter(adapter);
    }

    // Danh sách công ty lấy từ chính các đơn đã nộp; giữ lại lựa chọn cũ nếu còn tồn tại
    private void setupCompanySpinner(List<String> companies, String keepSelected) {
        List<String> items = new ArrayList<>();
        items.add(ALL_COMPANIES);
        items.addAll(companies);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, items);
        spinnerCompanyFilter.setAdapter(adapter);
        int index = keepSelected == null ? 0 : items.indexOf(keepSelected);
        spinnerCompanyFilter.setSelection(Math.max(index, 0));
    }

    private void loadApplications() {
        if (currentUid == null) return;

        db.collection("applications")
                .whereEqualTo("userId", currentUid)
                .orderBy("appliedDate", Query.Direction.DESCENDING)
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    allApplications.clear();
                    TreeSet<String> companies = new TreeSet<>();
                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        Application app = doc.toObject(Application.class);
                        app.setId(doc.getId());
                        allApplications.add(app);
                        String name = app.getCompanyName();
                        if (name != null && !name.trim().isEmpty()) companies.add(name.trim());
                    }

                    String keep = spinnerCompanyFilter.getSelectedItemPosition() > 0
                            ? (String) spinnerCompanyFilter.getSelectedItem() : null;
                    setupCompanySpinner(new ArrayList<>(companies), keep);
                    applyFilter();
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "Lỗi tải danh sách: " + e.getMessage(), Toast.LENGTH_LONG).show());
    }

    // Lọc đồng thời theo công ty và trạng thái
    private void applyFilter() {
        String company = spinnerCompanyFilter.getSelectedItemPosition() > 0
                ? (String) spinnerCompanyFilter.getSelectedItem() : null;
        int statusPos = spinnerStatusFilter.getSelectedItemPosition();
        String status = statusPos > 0 ? STATUS_VALUES[statusPos - 1] : null;

        applicationList.clear();
        for (Application app : allApplications) {
            boolean okCompany = company == null
                    || (app.getCompanyName() != null && company.equals(app.getCompanyName().trim()));
            boolean okStatus = status == null
                    || status.equals(Application.normalize(app.getStatus()));
            if (okCompany && okStatus) applicationList.add(app);
        }
        applicationAdapter.updateData(applicationList);

        if (applicationList.isEmpty()) {
            tvEmptyApplications.setText(allApplications.isEmpty()
                    ? "Bạn chưa ứng tuyển công việc nào"
                    : "Không có đơn phù hợp với bộ lọc");
            tvEmptyApplications.setVisibility(View.VISIBLE);
        } else {
            tvEmptyApplications.setVisibility(View.GONE);
        }
    }

    private void showCancelDialog(Application application) {
        // Chỉ cho phép hủy khi đang ở trạng thái "Đang chờ" (Pending)
        if (!Application.STATUS_PENDING.equals(Application.normalize(application.getStatus()))) {
            Toast.makeText(this, "Chỉ có thể hủy đơn đang ở trạng thái \"Đang chờ\"", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Hủy ứng tuyển")
                .setMessage("Bạn có chắc muốn hủy đơn ứng tuyển vào \"" + application.getJobTitle() + "\" không?")
                .setPositiveButton("Hủy đơn", (dialog, which) -> cancelApplication(application))
                .setNegativeButton("Không", null)
                .show();
    }

    private void cancelApplication(Application application) {
        db.collection("applications").document(application.getId())
                .delete()
                .addOnSuccessListener(unused -> {
                    Toast.makeText(this, "Đã hủy đơn ứng tuyển", Toast.LENGTH_SHORT).show();
                    loadApplications(); // load lại danh sách
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "Lỗi hủy đơn: " + e.getMessage(), Toast.LENGTH_SHORT).show());
    }
}