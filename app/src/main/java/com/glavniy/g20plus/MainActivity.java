package com.glavniy.g20plus;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

@SuppressLint("MissingPermission")
public class MainActivity extends AppCompatActivity {
    private WebView webView;
    private BluetoothAdapter btAdapter;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rxChar;

    private static final UUID SERVICE_UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID RX_UUID      = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID TX_UUID      = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID CCCD_UUID    = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestBlePermissions();

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new BleBridge(), "AndroidBLE");
        webView.loadUrl("file:///android_asset/index.html");

        BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        if (manager != null) {
            btAdapter = manager.getAdapter();
        }
    }

    private void requestBlePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{
                        Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.BLUETOOTH_SCAN
                }, 101);
            }
        } else {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION
                }, 102);
            }
        }
    }

    private void showToast(String msg) {
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show()
        );
    }

    private void sendToWeb(String js) {
        new Handler(Looper.getMainLooper()).post(() -> webView.evaluateJavascript(js, null));
    }

    public class BleBridge {
        @JavascriptInterface
        public void connectDevice(String macAddress) {
            if (btAdapter == null || !btAdapter.isEnabled()) {
                showToast("Bluetooth is off");
                return;
            }
            if (macAddress == null || macAddress.isEmpty()) {
                showToast("Invalid MAC address");
                return;
            }
            showToast("Connecting to " + macAddress + "...");
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    BluetoothDevice device = btAdapter.getRemoteDevice(macAddress.trim());
                    if (gatt != null) {
                        gatt.close();
                        gatt = null;
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        gatt = device.connectGatt(MainActivity.this, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
                    } else {
                        gatt = device.connectGatt(MainActivity.this, false, gattCallback);
                    }
                } catch (Exception e) {
                    showToast("Error: " + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void disconnect() {
            if (gatt != null) {
                gatt.disconnect();
                gatt.close();
                gatt = null;
            }
            sendToWeb("window.onBleStatus && window.onBleStatus('disconnected')");
        }

        @JavascriptInterface
        public void sendCommand(String cmd) {
            if (rxChar != null && gatt != null) {
                rxChar.setValue(cmd.getBytes(StandardCharsets.UTF_8));
                gatt.writeCharacteristic(rxChar);
            }
        }
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                showToast("Connected!");
                sendToWeb("window.onBleStatus && window.onBleStatus('connected')");
                g.discoverServices();
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                showToast("Disconnected (status: " + status + ")");
                sendToWeb("window.onBleStatus && window.onBleStatus('disconnected')");
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService service = g.getService(SERVICE_UUID);
            if (service == null) {
                showToast("Service UUID not found");
                return;
            }
            rxChar = service.getCharacteristic(RX_UUID);
            BluetoothGattCharacteristic txChar = service.getCharacteristic(TX_UUID);
            if (txChar != null) {
                g.setCharacteristicNotification(txChar, true);
                BluetoothGattDescriptor desc = txChar.getDescriptor(CCCD_UUID);
                if (desc != null) {
                    desc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    g.writeDescriptor(desc);
                }
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (TX_UUID.equals(c.getUuid())) {
                String value = new String(c.getValue(), StandardCharsets.UTF_8).trim();
                sendToWeb("window.onBleData && window.onBleData('" + value.replace("'", "") + "')");
            }
        }
    };
}
a
