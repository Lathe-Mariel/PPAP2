## 概要
PDF編集ソフトウェアです．  
長押しが右クリック扱いされるなど，液晶タブレットでも使いやすいようになっています．  
PDFを使った誌面校正ツールとして設計されています．赤入れに必要な機能に絞ってあるため，オフィスワークなど普通のPDF編集には向いていません．  
プロが使いやすいよう，ツール選択などの階層は浅くなっています．  

## ソフトウェア環境

| 項目 | 内容 |
| --- | --- |
| OS | Windows10, Windows 11 |
| JDK | Java 21 LTS |
| JavaFX | 22.0.2（Maven 依存として自動取得） |
| PDF ライブラリ | Apache PDFBox 3.0.7（Maven 依存として自動取得） |
| ビルドツール | Maven Wrapper（`mvnw` / `mvnw.cmd`） |
| 入力デバイス | マウス / 液晶タブレット（筆圧対応） |

事前に Java 21 をインストールし、`JAVA_HOME` 環境変数を設定してください。

## 2.2 起動方法

プロジェクトのルートディレクトリ（`pom.xml` があるフォルダ）で以下を実行します。  

- **Windows**:
  ```
  mvnw.cmd javafx:run
  ```
- **Linux / macOS**:
  ```
  ./mvnw javafx:run

リアルタイムで開発中のバージョンです．α版の最新機能も盛り込まれています．  

### FatJAR
javaコマンドにdist/ppap2-0.1.0.jarを渡すことでも起動できます．  
不定期でFatJARを生成し直します．β機能も入れますが，なるべくβであることを明示します．  

> cd dist  
> java -jar ppap2-0.2.0-SNAPSHOT-windows-fat.jar  

## 既知のバグ
PDFファイルを開くとき，たまにフォントなどがおかしくなります．再度開き直すと治ります．  

## License
Apache License 2.0
