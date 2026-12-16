package com.remotedesktop;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.util.List;

public class MainActivity extends Activity {
    static Connection connection; // chuyển kết nối đã đăng nhập sang RemoteActivity

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        EditText ip = findViewById(R.id.ip), password = findViewById(R.id.password);
        Button connect = findViewById(R.id.connect), find = findViewById(R.id.find);

        connect.setOnClickListener(v -> {
            String host = ip.getText().toString().trim(), pass = password.getText().toString();
            if (host.isEmpty()) { toast("Hãy nhập địa chỉ IP."); return; }
            connect.setEnabled(false);
            new Thread(() -> {
                try {
                    Connection c = Connection.open(host, pass);
                    runOnUiThread(() -> {
                        connect.setEnabled(true);
                        if (isDestroyed()) { c.close(); return; }
                        connection = c;
                        startActivity(new Intent(this, RemoteActivity.class));
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> { connect.setEnabled(true); toast("Không kết nối được: " + e.getMessage()); });
                }
            }).start();
        });

        find.setOnClickListener(v -> {
            find.setEnabled(false);
            new Thread(() -> {
                try {
                    List<String> hosts = Connection.find(2000);
                    runOnUiThread(() -> {
                        find.setEnabled(true);
                        if (isDestroyed()) return;
                        if (hosts.isEmpty()) { toast("Không tìm thấy máy nào."); return; }
                        new AlertDialog.Builder(this).setTitle("Chọn máy")
                            .setItems(hosts.toArray(new String[0]),
                                (d, i) -> ip.setText(hosts.get(i).split(" ")[0]))
                            .show();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> { find.setEnabled(true); toast("Lỗi tìm máy: " + e.getMessage()); });
                }
            }).start();
        });
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
}
