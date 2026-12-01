## 起動方法

| 項目 | 内容 |
| --- | --- |
| OS | Windows 11（動作確認）、Linux/macOS でも Maven Wrapper で起動可 |
| JDK | Java 21 LTS |
| JavaFX | 22.0.2（Maven 依存として自動取得） |
| PDF ライブラリ | Apache PDFBox 3.0.7（Maven 依存として自動取得） |
| ビルドツール | Maven Wrapper（`mvnw` / `mvnw.cmd`） |
| 入力デバイス | マウス / 液晶タブレット（筆圧対応） |

事前に Java 21 をインストールし、`JAVA_HOME` 環境変数を設定してください。

### 2.2 起動方法

プロジェクトのルートディレクトリ（`pom.xml` があるフォルダ）で以下を実行します。

- **Windows**:
  ```
  mvnw.cmd javafx:run
  ```
- **Linux / macOS**:
  ```
  ./mvnw javafx:run