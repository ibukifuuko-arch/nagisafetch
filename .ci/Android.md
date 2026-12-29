# Android 云端试编译

`android/test` 分支首次推送会跑一次，之后仅在流水线、Android 构建文件、清单、代码或资源改动时编译。CLI、README 与单独的 `android/app/src/main/assets/soc.json` 不会触发普通增量构建。新建分支时 CNB 不检查 `ifModify`。基于此配置的 `android-v*` 标签会校验标签是否等于 `android-v` 加应用版本；CLI 的 `v*` 标签不匹配。标签只生成候选包，不创建 Release。

构建使用 amd64、JDK 17、Gradle 8.10.2、Android 35 / Build Tools 35.0.0，复用依赖缓存。预览与候选包都编译未签名的 release 变体，不是 debuggable 包。只上传本次提交的 APK 和 SHA-256 校验文件（保留 7 天，权限跟随仓库）；不上传任何签名材料。

在 CNB 上打开此次提交，下载 `NagisaFetch-preview-unsigned.apk` 及同名 `.sha256` 文件。标签构建的文件名中 `preview` 换成 `candidate`。先核对提交来源及构建日志中的 SHA-256，再在可信的本地环境运行：

```sh
sha256sum -c NagisaFetch-preview-unsigned.apk.sha256
zipalign -c 4 NagisaFetch-preview-unsigned.apk
apksigner sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey --out NagisaFetch-preview.apk NagisaFetch-preview-unsigned.apk
apksigner verify --verbose --print-certs NagisaFetch-preview.apk
```

只在本地按提示输入密码。覆盖测试前对照旧 APK 的包名、versionCode 和签名证书；调试签名不能作为正式发行签名。不要签署来源不清的附件，不要将密钥或密码加入仓库。
