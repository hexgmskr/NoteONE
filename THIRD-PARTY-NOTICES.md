# 第三方组件与许可证

本应用（NoteONE）以二进制形式分发时包含下列第三方组件。各组件的版权归其各自所有者，按下列许可证授权。

版本号以 `gradle/libs.versions.toml` 为准；升级或新增依赖时同步本文件。

## 随 APK 分发

| 组件 | 版本 | 许可证 |
|---|---|---|
| AndroidX Core（`androidx.core:core-ktx`） | 1.10.1 | Apache License 2.0 |
| AndroidX Activity（`androidx.activity:activity-compose`） | 1.8.0 | Apache License 2.0 |
| AndroidX Lifecycle（`androidx.lifecycle:lifecycle-runtime-ktx`） | 2.6.1 | Apache License 2.0 |
| AndroidX Compose（BOM 2026.02.01：`ui`、`ui-graphics`、`material3`、`runtime`） | 2026.02.01 | Apache License 2.0 |
| AndroidX Room（`room-runtime`、`room-ktx`） | 2.8.5 | Apache License 2.0 |
| AndroidX SQLite（`androidx.sqlite:sqlite`） | 2.7.1 | Apache License 2.0 |
| **Reorderable**（`sh.calvin.reorderable:reorderable`，标签顺序页的拖动重排） | 3.1.0 | Apache License 2.0 |
| **SQLCipher for Android**（`net.zetetic:sqlcipher-android`，含 native 库） | 4.19.1 | **BSD 3-Clause**（全文见下） |
| Kotlin 标准库、`kotlinx-coroutines`（传递依赖，随 Kotlin 与 Lifecycle 引入） | 未显式声明 | Apache License 2.0 |

## 仅测试期使用（不随 APK 分发）

| 组件 | 版本 | 许可证 |
|---|---|---|
| JUnit 4 | 4.13.2 | Eclipse Public License 1.0 |
| AndroidX Test（`ext:junit`、`espresso-core`、`compose ui-test-junit4`） | 1.1.5 / 3.5.1 | Apache License 2.0 |
| Room Testing（`room-testing`） | 2.8.5 | Apache License 2.0 |
| `kotlinx-coroutines-test` | 1.9.0 | Apache License 2.0 |
| Compose `ui-tooling`、`ui-test-manifest`（仅 debug 构建） | 2026.02.01 | Apache License 2.0 |

## 许可证全文

- **Apache License 2.0**：<https://www.apache.org/licenses/LICENSE-2.0>（各 AAR 内亦随附 `META-INF/LICENSE`）
- **Eclipse Public License 1.0**：<https://www.eclipse.org/legal/epl-v10.html>
- **BSD 3-Clause（SQLCipher）**：

```
Copyright (c) 2008-2026, ZETETIC, LLC
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:
    * Redistributions of source code must retain the above copyright
      notice, this list of conditions and the following disclaimer.
    * Redistributions in binary form must reproduce the above copyright
      notice, this list of conditions and the following disclaimer in the
      documentation and/or other materials provided with the distribution.
    * Neither the name of the ZETETIC LLC nor the
      names of its contributors may be used to endorse or promote products
      derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY ZETETIC LLC ''AS IS'' AND ANY
EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL ZETETIC LLC BE LIABLE FOR ANY
DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
(INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

本文件不改变本项目自身的许可证。NoteONE 以 AGPL-3.0-or-later 发布，见 [LICENSE](LICENSE)。
