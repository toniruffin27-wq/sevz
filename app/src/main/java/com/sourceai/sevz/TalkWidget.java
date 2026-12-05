package com.sourceai.sevz;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

/** 1x1 one-tap "Talk to Sevz" widget. */
public class TalkWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { S.init(c); SevzWidget.refresh(c); }
}
