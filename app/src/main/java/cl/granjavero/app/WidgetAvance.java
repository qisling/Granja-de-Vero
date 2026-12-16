package cl.granjavero.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Widget pequeño (2x1) con el avance de Vero: estrellas y juegos de hoy. */
public class WidgetAvance extends AppWidgetProvider {
    static final String PREFS = "avance";

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, vistas(ctx));
    }

    static void refrescar(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, WidgetAvance.class));
        for (int id : ids) mgr.updateAppWidget(id, vistas(ctx));
    }

    static RemoteViews vistas(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int estrellas = p.getInt("estrellas", 0);
        String fecha = p.getString("fecha", "");
        int juegos = p.getInt("juegosHoy", 0);
        String premio = p.getString("premio", "");
        String hoy = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        if (!hoy.equals(fecha)) juegos = 0;

        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_avance);
        v.setTextViewText(R.id.w_estrellas, "⭐ " + estrellas + (premio.isEmpty() ? "" : "  " + premio));
        v.setTextViewText(R.id.w_hoy, juegos == 0 ? "Hoy aún no juega"
                : "Hoy: " + juegos + (juegos == 1 ? " juego ✓" : " juegos ✓"));

        Intent abrir = new Intent(ctx, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, abrir,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_raiz, pi);
        return v;
    }
}
