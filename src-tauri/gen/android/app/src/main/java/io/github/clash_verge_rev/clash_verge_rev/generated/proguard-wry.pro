# THIS FILE IS AUTO-GENERATED. DO NOT MODIFY!!

# Copyright 2020-2023 Tauri Programme within The Commons Conservancy
# SPDX-License-Identifier: Apache-2.0
# SPDX-License-Identifier: MIT

-keep class io.github.clash_verge_rev.clash_verge_rev.* {
  native <methods>;
}

-keep class io.github.clash_verge_rev.clash_verge_rev.WryActivity {
  public <init>(...);

  void setWebView(io.github.clash_verge_rev.clash_verge_rev.RustWebView);
  java.lang.Class getAppClass(...);
  int getId();
  java.lang.String getVersion();
  int startActivity(...);
}

-keep class io.github.clash_verge_rev.clash_verge_rev.Ipc {
  public <init>(...);

  @android.webkit.JavascriptInterface public <methods>;
}

-keep class io.github.clash_verge_rev.clash_verge_rev.RustWebView {
  public <init>(...);

  void loadUrlMainThread(...);
  void loadHTMLMainThread(...);
  void evalScript(...);
  java.lang.String getCookies(java.lang.String);
  void clearAllBrowsingData();
}

-keep class io.github.clash_verge_rev.clash_verge_rev.RustWebChromeClient,io.github.clash_verge_rev.clash_verge_rev.RustWebViewClient {
  public <init>(...);
}
