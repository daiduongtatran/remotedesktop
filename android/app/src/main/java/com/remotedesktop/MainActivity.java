package com.remotedesktop;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.util.List;

public class MainActivity extends Activity {
    static Connection connection; // chuyển kết nối đã đăng nhập sang RemoteActivity

    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.status);
        EditText ip = findViewById(R.id.ip), password = findViewById(R.id.password);
        Button connect = findViewById(R.id.connect), find = findViewById(R.id.find);

        connect.setOnClickListener(v -> {
            String host = ip.getText().toString().trim(), pass = password.getText().toString();
            if (host.isEmpty()) { show("Hãy nhập địa chỉ IP", true); return; }
            connect.setEnabled(false);
            show("Đang kết nối tới " + host + "...", false);
            new Thread(() -> {
                try {
                    Connection c = Connection.open(host, pass);
                    runOnUiThread(() -> {
                        connect.setEnabled(true);
                        if (isDestroyed()) { c.close(); return; }
                        status.setVisibility(View.GONE);
                        connection = c;
                        startActivity(new Intent(this, RemoteActivity.class));
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        connect.setEnabled(true);
                        show("Không kết nối được: " + e.getMessage(), true);
                    });
                }
            }).start();
        });

        find.setOnClickListener(v -> {
            find.setEnabled(false);
            show("Đang tìm máy...", false);
            new Thread(() -> {
                try {
                    List<String> hosts = Connection.find(2000);
                    runOnUiThread(() -> {
                        find.setEnabled(true);
                        if (isDestroyed()) return;
                        if (hosts.isEmpty()) { show("Không tìm thấy máy nào. Hãy nhập IP bằng tay", true); return; }
                        show("Tìm thấy " + hosts.size() + " máy", false);
                        new AlertDialog.Builder(this).setTitle("Chọn máy")
                            .setItems(hosts.toArray(new String[0]),
                                (d, i) -> ip.setText(hosts.get(i).split(" ")[0]))
                            .show();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> { find.setEnabled(true); show("Lỗi tìm máy: " + e.getMessage(), true); });
                }
            }).start();
        });
    }

    private void show(String text, boolean error) {
        status.setText(text);
        status.setTextColor(error ? 0xFFFF6B6B : 0xFFA1A1AA);
        status.setVisibility(View.VISIBLE);
    }
}
