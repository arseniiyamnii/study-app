package io.github.arseniiyamnii.study;

import android.Manifest;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@CapacitorPlugin(name = "Speech", permissions = { @Permission(alias = "mic", strings = { Manifest.permission.RECORD_AUDIO }) })
public class SpeechPlugin extends Plugin {
    private TextToSpeech tts;
    private boolean ready = false;
    private final Map<String, PluginCall> pending = new HashMap<>();
    private SpeechRecognizer recognizer;
    private PluginCall listenCall;

    @Override
    public void load() {
        tts = new TextToSpeech(getContext(), status -> ready = status == TextToSpeech.SUCCESS);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {}

            @Override
            public void onDone(String id) {
                PluginCall c = pending.remove(id);
                if (c != null) c.resolve();
            }

            @Override
            public void onError(String id) {
                PluginCall c = pending.remove(id);
                if (c != null) c.reject("Failed to read text.");
            }
        });
    }

    private ArrayList<Voice> voices() {
        ArrayList<Voice> out = new ArrayList<>();
        try {
            out.addAll(tts.getVoices());
        } catch (Exception ignored) {}
        Collections.sort(out, (a, b) -> a.getName().compareTo(b.getName()));
        return out;
    }

    @PluginMethod
    public void getSupportedVoices(PluginCall call) {
        JSArray arr = new JSArray();
        for (Voice v : voices()) {
            Locale l = v.getLocale();
            JSObject o = new JSObject();
            o.put("voiceURI", v.getName());
            o.put("name", l.getDisplayLanguage() + " " + l.getDisplayCountry());
            o.put("lang", l.toLanguageTag());
            o.put("localService", !v.isNetworkConnectionRequired());
            o.put("default", false);
            arr.put(o);
        }
        JSObject r = new JSObject();
        r.put("voices", arr);
        call.resolve(r);
    }

    @PluginMethod
    public void speak(PluginCall call) {
        if (!ready) {
            call.unavailable("Not yet initialized or not available on this device.");
            return;
        }
        String id = call.getCallbackId();
        tts.stop();
        for (PluginCall c : pending.values()) c.resolve();
        pending.clear();
        pending.put(id, call);
        tts.setLanguage(Locale.forLanguageTag(call.getString("lang", "el-GR")));
        tts.setSpeechRate(call.getFloat("rate", 1f));
        tts.setPitch(call.getFloat("pitch", 1f));
        int vi = call.getInt("voice", -1);
        if (vi >= 0) {
            ArrayList<Voice> vs = voices();
            if (vi < vs.size()) tts.setVoice(vs.get(vi));
        }
        Bundle p = new Bundle();
        p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, call.getFloat("volume", 1f));
        tts.speak(call.getString("text", ""), TextToSpeech.QUEUE_FLUSH, p, id);
    }

    @PluginMethod
    public void stop(PluginCall call) {
        tts.stop();
        for (PluginCall c : pending.values()) c.resolve();
        pending.clear();
        call.resolve();
    }

    @PluginMethod
    public void recognizeAvailable(PluginCall call) {
        JSObject r = new JSObject();
        r.put("available", SpeechRecognizer.isRecognitionAvailable(getContext()));
        r.put("permission", getPermissionState("mic").toString());
        call.resolve(r);
    }

    @PluginMethod
    public void recognize(PluginCall call) {
        if (getPermissionState("mic") != PermissionState.GRANTED) {
            requestPermissionForAlias("mic", call, "micCallback");
            return;
        }
        startListening(call);
    }

    @PermissionCallback
    private void micCallback(PluginCall call) {
        if (getPermissionState("mic") != PermissionState.GRANTED) {
            call.reject("Нет доступа к микрофону");
            return;
        }
        startListening(call);
    }

    private void startListening(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            if (!SpeechRecognizer.isRecognitionAvailable(getContext())) {
                call.reject("Распознавание речи недоступно на этом устройстве");
                return;
            }
            if (listenCall != null) {
                listenCall.reject("cancelled");
                listenCall = null;
            }
            if (recognizer != null) recognizer.destroy();
            tts.stop();
            listenCall = call;
            recognizer = SpeechRecognizer.createSpeechRecognizer(getContext());
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle b) { notifyListeners("listen", new JSObject().put("state", "ready")); }
                @Override public void onBeginningOfSpeech() { notifyListeners("listen", new JSObject().put("state", "speech")); }
                @Override public void onRmsChanged(float v) {}
                @Override public void onBufferReceived(byte[] b) {}
                @Override public void onEndOfSpeech() { notifyListeners("listen", new JSObject().put("state", "end")); }
                @Override public void onPartialResults(Bundle b) {}
                @Override public void onEvent(int t, Bundle b) {}

                @Override
                public void onError(int error) {
                    PluginCall c = listenCall;
                    listenCall = null;
                    if (c == null) return;
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        JSObject r = new JSObject();
                        r.put("matches", new JSArray());
                        c.resolve(r);
                        return;
                    }
                    c.reject(errorText(error), String.valueOf(error));
                }

                @Override
                public void onResults(Bundle b) {
                    PluginCall c = listenCall;
                    listenCall = null;
                    if (c == null) return;
                    ArrayList<String> m = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    JSArray arr = new JSArray();
                    if (m != null) for (String s : m) arr.put(s);
                    JSObject r = new JSObject();
                    r.put("matches", arr);
                    c.resolve(r);
                }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            String lang = call.getString("lang", "el-GR");
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getContext().getPackageName());
            recognizer.startListening(i);
        });
    }

    @PluginMethod
    public void stopRecognize(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            if (recognizer != null) recognizer.stopListening();
            call.resolve();
        });
    }

    private static String errorText(int e) {
        switch (e) {
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
            case SpeechRecognizer.ERROR_SERVER:
                return "Нет связи с сервисом распознавания — нужен интернет";
            case SpeechRecognizer.ERROR_AUDIO:
                return "Ошибка микрофона";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "Нет доступа к микрофону";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "Распознавание занято, попробуй ещё раз";
            case 12:
            case 13:
                return "Греческий язык для распознавания не установлен";
            default:
                return "Ошибка распознавания (" + e + ")";
        }
    }

    @Override
    protected void handleOnDestroy() {
        if (recognizer != null) recognizer.destroy();
        if (tts != null) tts.shutdown();
    }
}
