# LinkChoice · 链接打开方式

在 QQ 或微信里轻点网页链接，在链接旁选择「内置打开」「默认浏览器打开」或「复制链接」。每次点按都可以重新选择，微信公众号文章照常在微信内阅读。

**[下载最新版 APK](https://github.com/7854994/LinkChoice/releases/latest/download/LinkChoice-1.0.0.apk)** · [查看版本说明](https://github.com/7854994/LinkChoice/releases/latest)

## 安装与启用

需要 Android 8.1 或更高版本，以及已正常工作的 LSPosed。

1. 下载并安装 APK。已装过同签名测试版的用户可以覆盖安装。
2. 打开 LSPosed 管理器，在「模块」里启用「链接打开方式」。
3. 勾选 QQ（`com.tencent.mobileqq`）和微信（`com.tencent.mm`），然后强行停止并重新打开这两个应用。这是默认推荐的作用域，也可以手动添加其他应用。

## 点链接时会发生什么

| 选择 | 效果 |
| --- | --- |
| 内置打开 | 继续使用当前应用的网页浏览器。 |
| 默认浏览器打开 | 将网址交给 Android 设置中的默认浏览器。 |
| 复制链接 | 将完整网址写入系统剪贴板，保留查询参数和 `#` 后的片段。 |

轻点菜单外或按返回键即可取消。QQ 与微信共用圆角菜单，跟随系统浅色或深色模式；设备支持窗口模糊时会显示磨砂效果。

## 支持范围

- **普通网页**支持可识别的 HTTP 和 HTTPS 链接。部分入口会先进入应用的网页窗口，再显示菜单。
- **公众号文章**的常见网址和文章卡片会直接在微信中打开。小程序和文件沿用应用原来的打开方式。
- **QQ 首次打开网页**时，模块会尝试提前准备 QQ 的网页进程，以缩短选择「内置打开」后的等待。预热时不会传入聊天网址，系统省电或内存紧张时会跳过。
- **其他应用**能否使用，取决于应用打开网页的方式。模块不保存网址或打开方式记录。

真机验证环境为 Android 17、QQ 9.3.90、微信 8.0.80。

## 从源码构建

项目使用 JDK 17、Android SDK 35 和 Build Tools 35.0.0。可以用 Android Studio 打开项目，也可以使用 Python 脚本构建签名 APK。使用自己的签名文件，将口令放入环境变量 `LINKCHOICE_KEY_PASSWORD`。

```text
python build_local.py --android-jar <android.jar路径> --build-tools <Build-Tools目录> --jdk <JDK目录> --keystore <签名文件> --alias <密钥别名> --output LinkChoice-1.0.0.apk
```
