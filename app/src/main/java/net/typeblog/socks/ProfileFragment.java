package net.typeblog.socks;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import org.json.JSONArray;
import org.json.JSONObject;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.Intent;
import android.content.Context;
//import net.typeblog.socks.ActiveProxyMonitor;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.net.VpnService;
import android.os.Bundle;
import android.os.IBinder;
import android.preference.CheckBoxPreference;
import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.Toast;
import android.net.Uri;

import net.typeblog.socks.util.Constants;
import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.ProxySelector;
import net.typeblog.socks.util.Utility;
import net.typeblog.socks.util.ProxySelector;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
//import net.typeblog.socks.ActiveProxyMonitor;

import static net.typeblog.socks.util.Constants.*;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class ProfileFragment extends PreferenceFragment implements Preference.OnPreferenceClickListener, Preference.OnPreferenceChangeListener,
            CompoundButton.OnCheckedChangeListener {
        private ProfileManager mManager;
        private Profile mProfile;
    private static final String AWS_PROXY_HOST = "13.60.51.238";
    private static final int AWS_PROXY_PORT = 1080;
    private static final String AWS_PROXY_USER = "proxyuser";
    private static final String AWS_PROXY_PASS = "123456";

        private List<String> proxyList = new ArrayList<>();
//        private ActiveProxyMonitor proxyMonitor;
        private static final int REQUEST_CODE_IMPORT_PROXIES = 123; // или твой код
//        private ActiveProxyMonitor mMonitor;
        private Switch mSwitch;
        private Preference mPrefProxyLog;
        private StringBuilder logBuilder = new StringBuilder();
        private boolean mRunning = false;
        private boolean mStarting = false, mStopping = false;
        private static final int VPN_REQUEST_CODE = 1001;
        private IVpnService mBinder;
        private void appendToLog(String message) {
            if (mPrefProxyLog == null) return;

            if (logBuilder.length() > 3000) {
                logBuilder.setLength(0); // обнуляем, если слишком длинный лог
            }

            logBuilder.append(message).append("\n");
            mPrefProxyLog.setSummary(logBuilder.toString());
        }
        private final ServiceConnection mConnection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName p1, IBinder binder) {
                mBinder = IVpnService.Stub.asInterface(binder);

                try {
                    mRunning = mBinder.isRunning();
                } catch (Exception e) {
                    e.printStackTrace();
                }

                if (mRunning) {
                    updateState();
                }
            }

            @Override
            public void onServiceDisconnected(ComponentName p1) {
                mBinder = null;
            }
        };
        private void fetchProxyListFromServer() {
            new Thread(() -> {
                try {
                    URL url = new URL("https://proxy-api-i2d0.onrender.com/proxies");
                    HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(5000);
                    connection.setReadTimeout(5000);

                    BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                    StringBuilder responseBuilder = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        responseBuilder.append(line);
                    }
                    reader.close();
                    connection.disconnect();

                    JSONArray jsonArray = new JSONArray(responseBuilder.toString());
                    List<String> proxies = new ArrayList<>();
                    for (int i = 0; i < jsonArray.length(); i++) {
                        JSONObject obj = jsonArray.getJSONObject(i);

                        String ip = obj.optString("ip");
                        int port = obj.optInt("port");
                        String username = obj.optString("username");
                        String password = obj.optString("password");

                        // Формируем строку прокси в формате ip:port:username:password
                        String proxyString = String.format("%s:%d:%s:%s", ip, port, username, password);
                        proxies.add(proxyString);
                    }

                    Activity activity = getActivity();
                    if (activity != null) {
                        activity.runOnUiThread(() -> {
                            if (!proxies.isEmpty()) {
                                proxyList.clear();
                                proxyList.addAll(proxies);

                                ProxySelector.pickFastestProxy(proxyList,
                                        new ProxySelector.BestProxyCallback() {
                                            @Override
                                            public void onBestProxyFound(String bestProxy) {
                                                activity.runOnUiThread(() -> {
                                                    if (bestProxy != null) {
                                                        appendToLog("✅ Лучший прокси: " + bestProxy);
                                                        Log.i("ProxySelector", "Выбран прокси: " + bestProxy);
                                                        String[] parts = bestProxy.split(":");
                                                        if (parts.length >= 2) {
                                                            mProfile.setServer(parts[0]);
                                                            mProfile.setPort(Integer.parseInt(parts[1]));

                                                            if (parts.length >= 4) {
                                                                mProfile.setUsername(parts[2]);
                                                                mProfile.setPassword(parts[3]);
                                                                mProfile.setIsUserpw(true);
                                                            } else {
                                                                mProfile.setUsername("");
                                                                mProfile.setPassword("");
                                                                mProfile.setIsUserpw(false);
                                                            }

                                                            Utility.startVpn(activity, mProfile);
                                                            checkState();

                                                            Toast.makeText(activity, "Установлен прокси: " + bestProxy, Toast.LENGTH_SHORT).show();

                                                            proxyList.remove(bestProxy);
                                                            proxyList.add(0, bestProxy);

                                                            // startProxyMonitor();
                                                        } else {
                                                            Toast.makeText(activity, "Неверный формат прокси: " + bestProxy, Toast.LENGTH_SHORT).show();
                                                        }
                                                    } else {
                                                        appendToLog("❌ Не найден рабочий прокси.");
                                                        Toast.makeText(activity, "Не найден рабочий прокси", Toast.LENGTH_SHORT).show();
                                                    }
                                                });
                                            }
                                        },
                                        new ProxySelector.ProxyTestCallback() {
                                            @Override
                                            public void onProxyTestResult(String proxyStr, boolean success, String errorMessage) {
                                                activity.runOnUiThread(() -> {
                                                    String logLine = (success ? "🟢 OK" : "🔴 FAIL") + " — " + proxyStr;
                                                    if (errorMessage != null) logLine += " (" + errorMessage + ")";
                                                    appendToLog(logLine);
                                                });
                                            }
                                        }
                                );

                            } else {
                                Log.w("ProfileFragment", "Список прокси пуст.");
                            }
                        });
                    }

                } catch (Exception e) {
                    e.printStackTrace();
                    Log.e("ProfileFragment", "Ошибка при загрузке прокси: " + e.getMessage());
                }
            }).start();
        }
        private final Runnable mStateRunnable = new Runnable() {
            @Override
            public void run() {
                updateState();
                mSwitch.postDelayed(this, 1000);
            }
        };

        private ListPreference mPrefProfile, mPrefRoutes;

        private Preference mPrefImport;
        private EditTextPreference mPrefServer, mPrefPort, mPrefUsername, mPrefPassword,
                mPrefDns, mPrefDnsPort, mPrefAppList, mPrefUDPGW;
        private CheckBoxPreference mPrefUserpw, mPrefPerApp, mPrefAppBypass, mPrefIPv6, mPrefUDP, mPrefAuto;

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            addPreferencesFromResource(R.xml.settings);
            setHasOptionsMenu(true);
            mManager = new ProfileManager(getActivity().getApplicationContext());
            initPreferences();
            reload();
            // fetchProxyListFromServer();
        }

        @Override
        public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
            super.onCreateOptionsMenu(menu, inflater);
            inflater.inflate(R.menu.main, menu);

            MenuItem s = menu.findItem(R.id.switch_main);
            mSwitch = s.getActionView().findViewById(R.id.switch_action_button);
            mSwitch.setOnCheckedChangeListener(this);
            mSwitch.postDelayed(mStateRunnable, 1000);
            checkState();
        }

        @Override
        public boolean onOptionsItemSelected(MenuItem item) {
            int id = item.getItemId();
            if (id == R.id.prof_add) {
                addProfile();
                return true;
            } else if (id == R.id.prof_del) {
                removeProfile();
                return true;
            } else {
                return super.onOptionsItemSelected(item);
            }
        }

        @Override
        public boolean onPreferenceClick(Preference p) {
            // TODO: Implement this method
            return false;
        }

        @Override
        public boolean onPreferenceChange(Preference p, Object newValue) {
            if (p == mPrefProfile) {
                String name = newValue.toString();
                mProfile = mManager.getProfile(name);
                mManager.switchDefault(name);
                reload();
                return true;
            } else if (p == mPrefServer) {
                mProfile.setServer(newValue.toString());
                resetTextN(mPrefServer, newValue);
                return true;
            } else if (p == mPrefPort) {
                if (TextUtils.isEmpty(newValue.toString()))
                    return false;

                mProfile.setPort(Integer.parseInt(newValue.toString()));
                resetTextN(mPrefPort, newValue);
                return true;
            } else if (p == mPrefUserpw) {
                mProfile.setIsUserpw(Boolean.parseBoolean(newValue.toString()));
                return true;
            } else if (p == mPrefUsername) {
                mProfile.setUsername(newValue.toString());
                resetTextN(mPrefUsername, newValue);
                return true;
            } else if (p == mPrefPassword) {
                mProfile.setPassword(newValue.toString());
                resetTextN(mPrefPassword, newValue);
                return true;
            } else if (p == mPrefRoutes) {
                mProfile.setRoute(newValue.toString());
                resetListN(mPrefRoutes, newValue);
                return true;
            } else if (p == mPrefDns) {
                mProfile.setDns(newValue.toString());
                resetTextN(mPrefDns, newValue);
                return true;
            } else if (p == mPrefDnsPort) {
                if (TextUtils.isEmpty(newValue.toString()))
                    return false;

                mProfile.setDnsPort(Integer.parseInt(newValue.toString()));
                resetTextN(mPrefDnsPort, newValue);
                return true;
            } else if (p == mPrefPerApp) {
                mProfile.setIsPerApp(Boolean.parseBoolean(newValue.toString()));
                return true;
            } else if (p == mPrefAppBypass) {
                mProfile.setIsBypassApp(Boolean.parseBoolean(newValue.toString()));
                return true;
            } else if (p == mPrefAppList) {
                mProfile.setAppList(newValue.toString());
                return true;
            } else if (p == mPrefIPv6) {
                mProfile.setHasIPv6(Boolean.parseBoolean(newValue.toString()));
                return true;
            } else if (p == mPrefUDP) {
                mProfile.setHasUDP(Boolean.parseBoolean(newValue.toString()));
                return true;
            } else if (p == mPrefUDPGW) {
                mProfile.setUDPGW(newValue.toString());
                resetTextN(mPrefUDPGW, newValue);
                return true;
            } else if (p == mPrefAuto) {
                mProfile.setAutoConnect(Boolean.parseBoolean(newValue.toString()));
                return true;
            } else {
                return false;
            }
        }

        @Override
        public void onCheckedChanged(CompoundButton p1, boolean checked) {
            if (checked) {
                startVpn();
            } else {
                stopVpn();
            }
        }
        private void saveProxyList(List<String> proxies) {
            StringBuilder sb = new StringBuilder();
            for (String proxy : proxies) {
                sb.append(proxy).append("\n");
            }

            PreferenceManager.getDefaultSharedPreferences(getActivity())
                    .edit()
                    .putString("proxy_list", sb.toString().trim())
                    .apply();

            Toast.makeText(getActivity(), "Список прокси сохранён", Toast.LENGTH_SHORT).show();
        }
        private List<String> importProxyList(Uri uri) {
            List<String> proxies = new ArrayList<>();

            try {
                InputStream inputStream = getActivity().getContentResolver().openInputStream(uri);
                BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream));
                String line;

                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (!line.isEmpty() && line.contains(":")) {
                        proxies.add(line); // теперь сохраняем в список
                    }
                }

                reader.close();
                Toast.makeText(getActivity(), "Импортировано прокси: " + proxies.size(), Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                e.printStackTrace();
                Toast.makeText(getActivity(), "Ошибка импорта", Toast.LENGTH_SHORT).show();
            }

            return proxies;
        }

        @Override
        public void onActivityResult(int requestCode, int resultCode, Intent data) {
            super.onActivityResult(requestCode, resultCode, data);

            if (requestCode == REQUEST_CODE_IMPORT_PROXIES && resultCode == Activity.RESULT_OK) {
                if (data != null && data.getData() != null) {
                    List<String> proxies = importProxyList(data.getData());
                    saveProxyList(proxies);

                    // Выбрать самый быстрый прокси асинхронно
                    ProxySelector.pickFastestProxy(proxyList, new ProxySelector.BestProxyCallback() {
                        @Override
                        public void onBestProxyFound(String bestProxy) {
                            // твоя текущая логика
                        }
                    }, new ProxySelector.ProxyTestCallback() {
                        @Override
                        public void onProxyTestResult(String proxyStr, boolean success, String errorMessage) {
                            Activity activity = getActivity();
                            if (activity != null) {
                                activity.runOnUiThread(() -> {
                                    Toast.makeText(activity, proxyStr + ": " + (success ? "OK" : "FAIL") + " (" + errorMessage + ")", Toast.LENGTH_SHORT).show();
                                });
                            }
                        }
                    });
                }
                return;
            }

            // Если просто профиль изменён — запускаем VPN
            if (resultCode == Activity.RESULT_OK) {
                Activity activity = getActivity();
                if (activity != null) {
                    Utility.startVpn(activity, mProfile);
                    checkState();
                }
            }
        }
        private void openFilePicker() {
            Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("*/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(intent, "Выберите .txt с прокси"), REQUEST_CODE_IMPORT_PROXIES);
        }

    private void connectAwsProxy() {
        ProxySelector.testAndConnectAwsProxy(AWS_PROXY_HOST, AWS_PROXY_PORT, AWS_PROXY_USER, AWS_PROXY_PASS, (isAvailable, auth, errorMessage) -> {
            android.app.Activity activity = getActivity();
            if (activity == null) return;

            activity.runOnUiThread(() -> {
                if (isAvailable) {
                    appendToLog("✅ AWS-прокси работает: " + AWS_PROXY_HOST + ":" + AWS_PROXY_PORT);

                    mProfile.setServer(AWS_PROXY_HOST);
                    mProfile.setPort(AWS_PROXY_PORT);
                    if (auth != null) {
                        mProfile.setUsername(AWS_PROXY_USER);
                        mProfile.setPassword(AWS_PROXY_PASS);
                        mProfile.setIsUserpw(true);
                    } else {
                        mProfile.setUsername("");
                        mProfile.setPassword("");
                        mProfile.setIsUserpw(false);
                    }

                    Intent prepareIntent = VpnService.prepare(getActivity());
                    if (prepareIntent != null) {
                        startActivityForResult(prepareIntent, VPN_REQUEST_CODE);
                    } else {
                        Utility.startVpn(getActivity(), mProfile);
                        checkState(); // проверка состояния сразу после запуска
                    }

                } else {
                    String err = errorMessage != null ? errorMessage : "Прокси недоступен";
                    appendToLog("❌ " + err + ": " + AWS_PROXY_HOST + ":" + AWS_PROXY_PORT);
                    Toast.makeText(activity, err, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }
        private void initPreferences() {
            mPrefImport = findPreference("import_proxy_list");
            if (mPrefImport != null) {
                mPrefImport.setOnPreferenceClickListener(p -> {
                    openFilePicker();
                    return true;
                });
            }
            Preference connectAws = findPreference("connect_aws");
            if (connectAws != null) {
                connectAws.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                    @Override
                    public boolean onPreferenceClick(Preference preference) {
                        connectAwsProxy();
                        return true;
                    }
                });
            }
            mPrefProfile = (ListPreference) findPreference(PREF_PROFILE);
            mPrefProxyLog = findPreference("proxy_test_log");
            mPrefServer = (EditTextPreference) findPreference(PREF_SERVER_IP);
            mPrefPort = (EditTextPreference) findPreference(PREF_SERVER_PORT);
            mPrefUserpw = (CheckBoxPreference) findPreference(PREF_AUTH_USERPW);
            mPrefUsername = (EditTextPreference) findPreference(PREF_AUTH_USERNAME);
            mPrefPassword = (EditTextPreference) findPreference(PREF_AUTH_PASSWORD);
            mPrefRoutes = (ListPreference) findPreference(PREF_ADV_ROUTE);
            mPrefDns = (EditTextPreference) findPreference(PREF_ADV_DNS);
            mPrefDnsPort = (EditTextPreference) findPreference(PREF_ADV_DNS_PORT);
            mPrefPerApp = (CheckBoxPreference) findPreference(PREF_ADV_PER_APP);
            mPrefAppBypass = (CheckBoxPreference) findPreference(PREF_ADV_APP_BYPASS);
            mPrefAppList = (EditTextPreference) findPreference(PREF_ADV_APP_LIST);
            // mPrefIPv6 = (CheckBoxPreference) findPreference(PREF_IPV6_PROXY);
            // mPrefUDP = (CheckBoxPreference) findPreference(PREF_UDP_PROXY);
            // mPrefUDPGW = (EditTextPreference) findPreference(PREF_UDP_GW);
            mPrefAuto = (CheckBoxPreference) findPreference(PREF_ADV_AUTO_CONNECT);

            mPrefProfile.setOnPreferenceChangeListener(this);
            mPrefServer.setOnPreferenceChangeListener(this);
            mPrefPort.setOnPreferenceChangeListener(this);
            mPrefUserpw.setOnPreferenceChangeListener(this);
            mPrefUsername.setOnPreferenceChangeListener(this);
            mPrefPassword.setOnPreferenceChangeListener(this);
            mPrefRoutes.setOnPreferenceChangeListener(this);
            mPrefDns.setOnPreferenceChangeListener(this);
            mPrefDnsPort.setOnPreferenceChangeListener(this);
            mPrefPerApp.setOnPreferenceChangeListener(this);
            mPrefAppBypass.setOnPreferenceChangeListener(this);
            mPrefAppList.setOnPreferenceChangeListener(this);
            // mPrefIPv6.setOnPreferenceChangeListener(this);
            // mPrefUDP.setOnPreferenceChangeListener(this);
            // mPrefUDPGW.setOnPreferenceChangeListener(this);
            mPrefAuto.setOnPreferenceChangeListener(this);
        }

        private void reload() {
            if (mProfile == null) {
                mProfile = mManager.getDefault();
            }

            mPrefProfile.setEntries(mManager.getProfiles());
            mPrefProfile.setEntryValues(mManager.getProfiles());
            mPrefProfile.setValue(mProfile.getName());
            mPrefRoutes.setValue(mProfile.getRoute());
            resetList(mPrefProfile, mPrefRoutes);

            mPrefUserpw.setChecked(mProfile.isUserPw());
            mPrefPerApp.setChecked(mProfile.isPerApp());
            mPrefAppBypass.setChecked(mProfile.isBypassApp());
            // mPrefIPv6.setChecked(mProfile.hasIPv6());
            // mPrefUDP.setChecked(mProfile.hasUDP());
            mPrefAuto.setChecked(mProfile.autoConnect());

            mPrefServer.setText(mProfile.getServer());
            mPrefPort.setText(String.valueOf(mProfile.getPort()));
            mPrefUsername.setText(mProfile.getUsername());
            mPrefPassword.setText(mProfile.getPassword());
            mPrefDns.setText(mProfile.getDns());
            mPrefDnsPort.setText(String.valueOf(mProfile.getDnsPort()));
            // mPrefUDPGW.setText(mProfile.getUDPGW());
            resetText(mPrefServer, mPrefPort, mPrefUsername, mPrefPassword, mPrefDns, mPrefDnsPort);

            mPrefAppList.setText(mProfile.getAppList());
        }

        private void resetList(ListPreference... pref) {
            for (ListPreference p : pref)
                p.setSummary(p.getEntry());
        }

        private void resetListN(ListPreference pref, Object newValue) {
            pref.setSummary(newValue.toString());
        }

        private void resetText(EditTextPreference... pref) {
            for (EditTextPreference p : pref) {
                if ((p.getEditText().getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != InputType.TYPE_TEXT_VARIATION_PASSWORD) {
                    p.setSummary(p.getText());
                } else {
                    if (p.getText().length() > 0)
                        p.setSummary(String.format(Locale.US,
                                String.format(Locale.US, "%%0%dd", p.getText().length()), 0)
                                .replace("0", "*"));
                    else
                        p.setSummary("");
                }
            }
        }

        private void resetTextN(EditTextPreference pref, Object newValue) {
            if ((pref.getEditText().getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != InputType.TYPE_TEXT_VARIATION_PASSWORD) {
                pref.setSummary(newValue.toString());
            } else {
                String text = newValue.toString();
                if (text.length() > 0)
                    pref.setSummary(String.format(Locale.US,
                            String.format(Locale.US, "%%0%dd", text.length()), 0)
                            .replace("0", "*"));
                else
                    pref.setSummary("");
            }
        }

        private void addProfile() {
            final EditText e = new EditText(getActivity());
            e.setSingleLine(true);

            new AlertDialog.Builder(getActivity())
                    .setTitle(R.string.prof_add)
                    .setView(e)
                    .setPositiveButton(android.R.string.ok, (d, which) -> {
                        String name = e.getText().toString().trim();

                        if (!TextUtils.isEmpty(name)) {
                            Profile p = mManager.addProfile(name);

                            if (p != null) {
                                mProfile = p;
                                reload();
                                return;
                            }
                        }

                        Toast.makeText(getActivity(),
                                String.format(getString(R.string.err_add_prof), name),
                                Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(android.R.string.cancel, (d, which) -> {

                    })
                    .create().show();
        }

        private void removeProfile() {
            new AlertDialog.Builder(getActivity())
                    .setTitle(R.string.prof_del)
                    .setMessage(String.format(getString(R.string.prof_del_confirm), mProfile.getName()))
                    .setPositiveButton(android.R.string.ok, (d, which) -> {
                        if (!mManager.removeProfile(mProfile.getName())) {
                            Toast.makeText(getActivity(),
                                    getString(R.string.err_del_prof, mProfile.getName()),
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            mProfile = mManager.getDefault();
                            reload();
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, (d, which) -> {

                    })
                    .create().show();
        }

        private void checkState() {
            mRunning = false;
            mSwitch.setEnabled(false);
            mSwitch.setOnCheckedChangeListener(null);

            if (mBinder == null) {
                getActivity().bindService(new Intent(getActivity(), SocksVpnService.class), mConnection, 0);
            }
        }

        private void updateState() {
            if (mBinder == null) {
                mRunning = false;
            } else {
                try {
                    mRunning = mBinder.isRunning();
                } catch (Exception e) {
                    mRunning = false;
                }
            }

            mSwitch.setChecked(mRunning);

            if ((!mStarting && !mStopping) || (mStarting && mRunning) || (mStopping && !mRunning)) {
                mSwitch.setEnabled(true);
            }

            if (mStarting && mRunning) {
                mStarting = false;
            }

            if (mStopping && !mRunning) {
                mStopping = false;
            }

            mSwitch.setOnCheckedChangeListener(ProfileFragment.this);
        }

        private void startVpn() {
            mStarting = true;
            Intent i = VpnService.prepare(getActivity());

            if (i != null) {
                startActivityForResult(i, 0);
            } else {
                onActivityResult(0, Activity.RESULT_OK, null);
            }
        }

        private void stopVpn() {
            if (mBinder == null)
                return;

            mStopping = true;

            try {
                mBinder.stop();
            } catch (Exception e) {
                e.printStackTrace();
            }

            mBinder = null;

            getActivity().unbindService(mConnection);
            checkState();
        }
        private final BroadcastReceiver logReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String logText = intent.getStringExtra("vpn_status");
                Log.w("VPN_STATUS_LOG","HELLOHELLOHELLOHELLOHELLOHELLOHELLOHELLOHELLOHELLO");
                if (logText != null) {
                    appendToLog(logText);
                }
            }
        };
        @Override
        public void onResume() {
            super.onResume();
            Activity activity = getActivity();
            if (activity != null) {
                IntentFilter filter = new IntentFilter("vpn_status");
                activity.registerReceiver(logReceiver, filter);
            }
        }

        @Override
        public void onPause() {
            super.onPause();
            Activity activity = getActivity();
            if (activity != null) {
                activity.unregisterReceiver(logReceiver);
            }
        }
    }
