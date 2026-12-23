package at.aaron.socialdownloader;

import android.app.Activity;
import android.graphics.Color;
import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;

public final class InstagramLoginActivity extends Activity {
    private WebView browser;
    private Button done;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        var box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xff10131c);
        box.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        var caption=new TextView(this);
        caption.setText("Instagram · www.instagram.com");
        caption.setTextColor(Color.WHITE);
        caption.setPadding(16,12,16,8);
        box.addView(caption);
        var controls=new LinearLayout(this);
        box.addView(controls);
        done=new Button(this);
        done.setText("Anmeldung verwenden");
        done.setEnabled(false);
        done.setOnClickListener(v->{
            if (!InstagramSession.usable()) return;
            CookieManager.getInstance().flush();
            setResult(RESULT_OK,new Intent().putExtra("instagramPost",getIntent().getStringExtra("instagramPost")));
            finish();
        });
        controls.addView(done,new LinearLayout.LayoutParams(0,-2,1));
        var exit=new Button(this);
        exit.setText("Schließen");
        exit.setOnClickListener(v->finish());
        controls.addView(exit);
        var signOut=new Button(this);
        signOut.setText("Abmelden");
        signOut.setOnClickListener(v->{
            done.setEnabled(false);
            CookieManager.getInstance().removeAllCookies(removed->{
                if(browser==null)return;
                CookieManager.getInstance().flush();
                WebStorage.getInstance().deleteAllData();
                browser.clearHistory();
                browser.loadUrl(InstagramSession.LOGIN);
            });
        });
        controls.addView(signOut);
        browser=new WebView(this);
        browser.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        WebSettings settings=browser.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(browser,false);
        browser.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view,int progress) {
                done.setEnabled(InstagramSession.webPage(view.getUrl()) && InstagramSession.usable());
            }
        });
        browser.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() && !InstagramSession.webPage(request.getUrl().toString());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request) {
                if(request.isForMainFrame() && !InstagramSession.webPage(request.getUrl().toString()))
                    return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
                return null;
            }
            @Override public void onPageFinished(WebView view,String url) {
                done.setEnabled(InstagramSession.webPage(url) && InstagramSession.usable());
            }
        });
        box.addView(browser,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(box);
        browser.loadUrl(InstagramSession.LOGIN);
    }
    @Override public void onDestroy() {
        if(browser!=null) {
            browser.stopLoading();
            ((android.view.ViewGroup)browser.getParent()).removeView(browser);
            browser.destroy();
            browser=null;
        }
        super.onDestroy();
    }
}
