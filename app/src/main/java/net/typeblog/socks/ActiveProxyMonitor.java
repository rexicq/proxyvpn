//public class ActiveProxyMonitor {
//
//    public interface ProxyListProvider {
//        List<String> getProxyList();
//    }
//
//    public interface ProxySwitchCallback {
//        void onSwitch(String newProxy);
//    }
//
//    private final ProxyListProvider listProvider;
//    private final ProxySwitchCallback switchCallback;
//    private final Handler handler;
//    private final Activity activity;  // <-- добавили ссылку на Activity
//    private String current;
//    private boolean running = false;
//
//    public ActiveProxyMonitor(Activity activity, ProxyListProvider listProvider, ProxySwitchCallback switchCallback) {
//        this.activity = activity;
//        this.listProvider = listProvider;
//        this.switchCallback = switchCallback;
//        this.handler = new Handler(Looper.getMainLooper());
//    }
//
//    public void start(String currentProxy) {
//        if (!running) {
//            running = true;
//            this.current = currentProxy;
//            scheduleNext();
//        }
//    }
//
//    public void stop() {
//        running = false;
//        handler.removeCallbacksAndMessages(null);
//    }
//
//    private void scheduleNext() {
//        handler.postDelayed(this::checkCurrentProxy, 10000); // каждые 10 секунд
//    }
//
//    private void checkCurrentProxy() {
//        if (!running) return;
//
//        ProxySelector.testProxyLatency(current, new LatencyCallback() {
//            @Override
//            public void onLatencyMeasured(String proxy, long latency) {
//                // ничего не делаем здесь, ждем тест скорости
//            }
//        }, new SpeedTestCallback() {
//            @Override
//            public void onSpeedResult(String proxy, float speedMbps) {
//                boolean bad = speedMbps < 0.5f;
//                Log.d("ActiveProxyMonitor", "Результат скорости: " + speedMbps + " Мбит/с");
//
//                if (activity != null) {
//                    if (bad) {
//                        Log.w("ActiveProxyMonitor", "Прокси плохой (скорость " + speedMbps + " Мбит/с), ищем другой...");
//                        activity.runOnUiThread(() ->
//                                Toast.makeText(activity, "Прокси плохой: " + speedMbps + " Мбит/с, ищем другой...", Toast.LENGTH_SHORT).show()
//                        );
//
//                        List<String> proxies = listProvider.getProxyList();
//                        ProxySelector.pickFastestProxy(proxies, new BestProxyCallback() {
//                            @Override
//                            public void onBestProxyFound(String best) {
//                                if (best != null && !best.equals(current)) {
//                                    Log.i("ActiveProxyMonitor", "Переключаемся на: " + best);
//                                    activity.runOnUiThread(() ->
//                                            Toast.makeText(activity, "Переключаемся на новый прокси: " + best, Toast.LENGTH_SHORT).show()
//                                    );
//
//                                    current = best;
//                                    switchCallback.onSwitch(best);
//                                } else {
//                                    Log.w("ActiveProxyMonitor", "Нет подходящего прокси для замены.");
//                                    activity.runOnUiThread(() ->
//                                            Toast.makeText(activity, "Нет подходящего прокси для замены", Toast.LENGTH_SHORT).show()
//                                    );
//                                }
//                                scheduleNext();
//                            }
//                        });
//                    } else {
//                        Log.i("ActiveProxyMonitor", "Прокси в порядке (скорость " + speedMbps + " Мбит/с)");
//                        activity.runOnUiThread(() ->
//                                Toast.makeText(activity, "Прокси в порядке: " + speedMbps + " Мбит/с", Toast.LENGTH_SHORT).show()
//                        );
//                        scheduleNext();
//                    }
//                } else {
//                    scheduleNext(); // на всякий случай, если activity == null
//                }
//            }
//        });
//    }
//}