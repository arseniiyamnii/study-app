package io.github.arseniiyamnii.study;

import android.content.Context;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "Widget")
public class WidgetPlugin extends Plugin {
    @PluginMethod
    public void update(PluginCall call) {
        JSObject d = call.getObject("data");
        if (d == null) {
            call.reject("no data");
            return;
        }
        getContext().getSharedPreferences(StudyWidget.PREFS, Context.MODE_PRIVATE).edit().putString("data", d.toString()).apply();
        StudyWidget.refresh(getContext());
        call.resolve();
    }

    @Override
    protected void handleOnPause() {
        StudyWidget.refresh(getContext());
    }
}
