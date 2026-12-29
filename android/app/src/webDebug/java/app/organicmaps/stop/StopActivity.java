package app.organicmaps.stop;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.media.AudioAttributes;
import android.os.*;
import android.widget.*;
import java.util.regex.*;

public class StopActivity extends Activity {
  private EditText point, radius;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setPadding(48, 96, 48, 48);
    SharedPreferences saved = getSharedPreferences("stop", MODE_PRIVATE);

    point = new EditText(this);
    point.setHint("Координаты: 50.450100, 30.523400");
    point.setText(saved.getString("point", ""));
    radius = new EditText(this);
    radius.setHint("За сколько метров");
    radius.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
    radius.setText(saved.getString("radius", "400"));

    Button start = new Button(this);
    start.setText("Старт");
    start.setOnClickListener(v -> start());
    Button stop = new Button(this);
    stop.setText("Стоп");
    stop.setOnClickListener(v -> stopService(new Intent(this, AlarmService.class)));

    box.addView(point);
    box.addView(radius);
    box.addView(start);
    box.addView(stop);
    setContentView(box);

    if (Build.VERSION.SDK_INT >= 33)
      requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION,
          Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}, 1);
    else if (Build.VERSION.SDK_INT >= 23)
      requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION,
          Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
  }

  private void start() {
    Matcher m = Pattern.compile("(-?\\d+\\.\\d+)\\s*,\\s*(-?\\d+\\.\\d+)")
        .matcher(point.getText().toString());
    if (!m.find() || radius.getText().length() == 0) {
      toast("Проверьте координаты и расстояние");
      return;
    }
    if (Build.VERSION.SDK_INT >= 23
        && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
      toast("Разрешите точную геолокацию в настройках");
      return;
    }
    getSharedPreferences("stop", MODE_PRIVATE).edit()
        .putString("point", point.getText().toString())
        .putString("radius", radius.getText().toString()).apply();
    Intent i = new Intent(this, AlarmService.class)
        .putExtra("lat", Double.parseDouble(m.group(1)))
        .putExtra("lon", Double.parseDouble(m.group(2)))
        .putExtra("radius", Float.parseFloat(radius.getText().toString()));
    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
    else startService(i);
    toast("Слежу за остановкой");
  }

  private void toast(String text) {
    Toast.makeText(this, text, Toast.LENGTH_LONG).show();
  }

  public static class AlarmService extends Service implements LocationListener {
    private double lat, lon;
    private float radius;

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
      if (i == null) { stopSelf(); return START_NOT_STICKY; }
      lat = i.getDoubleExtra("lat", 0);
      lon = i.getDoubleExtra("lon", 0);
      radius = i.getFloatExtra("radius", 400);
      if (Build.VERSION.SDK_INT >= 26) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
            "stop_wait", "Слежение", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel alert = new NotificationChannel(
            "stop_alert", "Моя остановка", NotificationManager.IMPORTANCE_HIGH);
        alert.enableVibration(true);
        nm.createNotificationChannel(alert);
      }
      startForeground(71, note("stop_wait", "Жду вашу остановку"));
      try {
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        lm.removeUpdates(this);
        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 0, this);
      } catch (SecurityException e) {
        stopSelf();
      }
      return START_NOT_STICKY;
    }

    private Notification note(String channel, String text) {
      Notification.Builder b = Build.VERSION.SDK_INT >= 26
          ? new Notification.Builder(this, channel) : new Notification.Builder(this);
      PendingIntent open = PendingIntent.getActivity(this, 0,
          new Intent(this, StopActivity.class), PendingIntent.FLAG_IMMUTABLE);
      return b.setSmallIcon(android.R.drawable.ic_dialog_map)
          .setContentTitle("Моя остановка").setContentText(text)
          .setContentIntent(open).build();
    }

    @Override
    public void onLocationChanged(Location here) {
      float[] d = new float[1];
      Location.distanceBetween(here.getLatitude(), here.getLongitude(), lat, lon, d);
      if (d[0] > radius || here.getAccuracy() > 200) return;
      getSystemService(NotificationManager.class)
          .notify(72, note("stop_alert", "Пора готовиться к выходу!"));
      Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
      long[] pattern = {0, 800, 400, 800, 400, 800};
      v.vibrate(pattern, -1, new AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ALARM).build());
      stopSelf();
    }

    @Override
    public void onProviderEnabled(String p) {}
    @Override
    public void onProviderDisabled(String p) {}
    @Override
    public void onStatusChanged(String p, int s, Bundle e) {}

    @Override
    public void onDestroy() {
      ((LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(this);
    }
  }
}
