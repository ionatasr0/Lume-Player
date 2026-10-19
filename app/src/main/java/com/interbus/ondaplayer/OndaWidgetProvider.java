package com.interbus.ondaplayer;

import android.appwidget.*;
import android.content.*;
import android.os.Bundle;

public class OndaWidgetProvider extends AppWidgetProvider {
  protected boolean compact(){return false;}
  @Override public void onUpdate(Context context,AppWidgetManager manager,int[] ids){for(int id:ids)OndaWidgets.update(context,manager,id,compact());}
  @Override public void onAppWidgetOptionsChanged(Context context,AppWidgetManager manager,int id,Bundle options){OndaWidgets.update(context,manager,id,compact());}
  @Override public void onRestored(Context context,int[] oldIds,int[] newIds){onUpdate(context,AppWidgetManager.getInstance(context),newIds);}
  @Override public void onReceive(Context context,Intent intent){
    super.onReceive(context,intent);
    if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))OndaWidgets.updateAll(context);
  }
}
