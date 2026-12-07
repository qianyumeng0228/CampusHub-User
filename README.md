# 经贸校园通 Android App

河北经贸大学校园服务聚合客户端，使用 Kotlin + Jetpack Compose 构建。

## 功能

- 首页课程、校园服务快捷入口
- 课表查询与教务登录态管理
- 成绩、考试、空教室、绩点查询
- 校园跑路线、记录与自动打卡
- 图书馆座位入口
- 浴室、洗衣、开水房、快递、一卡通等生活服务
- 体测成绩查询
- 邮箱账号注册、登录、找回密码
- 会员中心与会员权益

## 构建

```bash
./gradlew :app:assembleDebug
```

生成文件：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 说明

App 内的学校服务入口以学校实际服务端为准；登录态、账号密码和 token 只保存在本机，不上传到源码仓库。此仓库不含管理端、服务端密钥、邮件服务凭据和生产环境配置。

## 目录

```text
app/                         Android 用户端
gradle/                      Gradle wrapper
build.gradle.kts             项目构建配置
settings.gradle.kts          Gradle 模块配置
```

## 下载正式签名版

- [GitHub Releases v0.5.2](https://github.com/qianyumeng0228/CampusHub-User/releases/tag/v0.5.3)
- APK: `CampusHub-v0.5.3-release-signed.apk`
