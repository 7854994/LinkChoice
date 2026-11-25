# 链接打开方式

Android 8.1 及以上的 LSPosed 模块。点按可识别的网页链接后，从弹出菜单选择「内置打开」或「默认浏览器打开」。按返回键或点菜单外可取消。

## 安装与使用

1. 安装 APK，到 LSPosed 管理器的「模块」页启用「链接打开方式」。
2. 作用域默认推荐 QQ（com.tencent.mobileqq）和微信（com.tencent.mm）。其他应用可以手动勾选。
3. 强行停止并重新打开刚勾选的应用，再点聊天里的普通网页链接。模块没有桌面图标。
4. 要更换用于外部打开的浏览器，在 Android 系统的「默认应用」中更改浏览器。没有默认浏览器且有多个候选时，模块会列出可选浏览器。

## 支持的入口

1.0.1 增加聊天富文本的点击处理。在 QQ、微信把文字链接交给网页之前就可以选择打开方式。内置打开继续执行应用原有的点击回调。不同应用和版本使用的富文本实现有差异。

模块识别应用启动自家网页 Activity 时传入的 HTTP 或 HTTPS 地址。典型入口包括微信 WebViewUI 的 rawUrl、QQBrowserActivity 的 url，以及手动添加的应用中采用类似参数的网页 Activity。链接有查询参数或片段时一并传递。站点需要应用内登录时，外部浏览器会使用自己的登录状态。

使用已有 WebView 直接加载的页面、用不透明标识传递的卡片、小程序等入口可能继续走应用原有流程。不同版本的 QQ、微信可能使用不同入口。取消点按后可以重新选择，模块不保存打开偏好或网址。

## 构建

可以使用 Android Studio 导入本目录。Gradle 配置使用 Android Gradle Plugin 8.7.3、Gradle 8.9、JDK 17 和 Android SDK 35；Xposed API 82 是仅编译依赖。

本次交付的 APK 使用 build_local.py 构建。复现此构建需要 Python 3、JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和自己的签名密钥。将密钥口令放在 LINKCHOICE_KEY_PASSWORD 环境变量中，再运行以下命令。签名密钥由构建者保管。

```text
python build_local.py --android-jar <android.jar路径> --build-tools <35.0.0目录> --jdk <JDK目录> --keystore <密钥文件> --alias <密钥别名> --output LinkChoice.apk
```

## 验证范围

在 Android 11 模拟器的测试应用中，分别调用从官方 QQ 9.3.90 和微信 8.0.80 安装包提取的链接点击类，验证了弹出菜单、取消、交给默认浏览器并保留查询参数和片段。原有 Activity 打开流程的内置、外部、取消与返回结果也经过回归测试。完整客户端登录后的聊天场景仍需真机验证。

若点击后没有菜单，可在 LSPosed 日志中搜索 `LinkChoice 1.0.1`。`loaded` 表示模块已进入相应进程，`link callbacks` 给出已挂接的专用点击方法数。首次成功显示菜单时会记录 `menu span` 或 `menu activity`。这些日志不包含网址或聊天内容。
