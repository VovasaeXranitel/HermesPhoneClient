package local.hermes.mobile;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class HermesWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.hermes_widget);
            views.setOnClickPendingIntent(R.id.widget_chat, open(context, "chat", 41));
            views.setOnClickPendingIntent(R.id.widget_control, open(context, "control", 42));
            views.setOnClickPendingIntent(R.id.widget_tasks, open(context, "tasks", 43));
            views.setOnClickPendingIntent(R.id.widget_root, open(context, "", 44));
            appWidgetManager.updateAppWidget(appWidgetId, views);
        }
    }

    private PendingIntent open(Context context, String screen, int requestCode) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.putExtra("screen", screen);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }
}
