package org.fcitx.fcitx5.android.input.voice;

import android.content.Context;
import com.iflytek.sparkchain.core.SparkChain;
import com.iflytek.sparkchain.core.SparkChainConfig;
import com.iflytek.sparkchain.core.common.ApiType;
import com.iflytek.sparkchain.core.asr.RegionType;
import com.iflytek.sparkchain.core.rtasr.RTASR;
import com.iflytek.sparkchain.core.rtasr.RTASRCallbacks;

// 每个识别会话独占一个 RTASR，进程初始化由串行工作线程管理。
final class MsftAsr {
    interface Listener {
        void result(int status, String text, String sid);
        void error(int code, String sid);
    }

    private final RTASR current = new RTASR(null, RegionType.MSFT_TYPE);

    static int init(Context context, OverseasAccount account) {
        return SparkChain.getInst().init(context.getApplicationContext(), SparkChainConfig.builder()
                .appID(account.getAppId()).apiKey(account.getApiKey())
                .apiSecret(account.getApiSecret()).uid(account.getUid())
                .apiType(ApiType.TYPE_SG).workDir(context.getNoBackupFilesDir().getAbsolutePath())
                .logLevel(100));
    }

    int start(String locale, Listener listener) {
        current.lang("msft");
        current.OstDomain("ist_mul_msft");
        current.OstAccent("mandarin");
        current.setParams("language_name", locale);
        current.OstDwa("wpgs");
        current.OstFormat("audio/L16;rate=16000");
        current.OstEncoding("raw");
        current.registerCallbacks(new RTASRCallbacks() {
            public void onResult(RTASR.RtAsrResult result, Object tag) {
                listener.result(result.getStatus(), result.getData() == null ? "" : result.getData(), result.getSid());
            }
            public void onError(RTASR.RtAsrError error, Object tag) {
                listener.error(error.getCode(), error.getSid());
            }
        });
        return current.start(null);
    }

    int write(byte[] pcm) { return current.write(pcm); }
    void finish() { current.stop(); }
    void cancel() { current.stop(true); }
}
