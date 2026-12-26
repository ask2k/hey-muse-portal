# KAIGIO MeePet × Muse（`hey-muse-portal`）構築・カスタマイズまとめ

作成日: 2026-12-26  
対象端末: **KAIGIO MeePet**（Android 10 / `arm64-v8a` / ビルド `1.2.3`）  
対象リポジトリ: `pgodlews/hey-muse-portal`（Fork: `ask2k/hey-muse-portal` / ブランチ: `muse`）

---

## 1. 最終構成まとめ

| 項目 | 内容 |
| :--- | :--- |
| 端末 / OS | KAIGIO MeePet（Android 10 / `arm64-v8a` / ビルド `1.2.3`） |
| Wi-Fi IP（参考） | `192.168.10.225`（ワイヤレス ADB ポート `5555`） |
| 導入ランチャー | KISS Launcher（`fr.neamar.kiss`）※純正ホームのロックタスク回避用 |
| Muse クライアント | `io.github.pgodlews.heymuse`（`ask2k/hey-muse-portal` の Actions ビルド） |
| 電源運用 | **純正 AC アダプター（5V/3A 等）常時接続**（PC USB 給電は放電する） |
| Muse 連携ファイル | `workspace/dashboard/today.md`（予定・記憶）<br>`workspace/dashboard/usage.json`（トークン利用状況） |
| 音声・ウェイクワード | `sensitivity = 1.0`（しきい値 `0.80`） / `mic_gain = 1.0` / `voice_processing = false` |
| オフライン案内音声 | Microsoft Haruka（ja-JP, 16kHz 16-bit mono PCM）を `res/raw/` に同梱 |

---

## 2. 初期セットアップ手順（ゼロから再現する場合）

### 2-1. 事前準備（PC・アカウント側）
- Windows PC（今回の環境では以下を使用）
  - `adb`: `C:\Users\ask20\AppData\Local\Android\Sdk\platform-tools\adb.exe`
  - Git / GitHub CLI (`gh`)
- Muse 専用アカウントを作成
- `https://gadgets.muse.ai` の **Account → SDK tokens** から `mgst_` で始まる SDK トークンを発行（**秘密情報のため共有・コミットしない**）
- GitHub Actions から `hey-muse.apk` を取得（または Fork して自作ビルド）
- `KISS Launcher` の APK を GitHub Releases（`Neamar/KISS`）から取得

### 2-2. MeePet 側の初期設定とロックタスク解除
1. MeePet を Wi-Fi に接続し、Bluetooth を ON にする。
2. ホーム画面左上のメニュー（または電源ボタン短押し）→ **［MeePetの設定］→［インターネット接続］→［Wi-Fi］**。
3. 右上の **虫眼鏡（検索）アイコン** から **「ビルド番号」** を開いて **7回連続タップ**（開発者向けオプション有効化）。
4. **「開発者向けオプション」** を開き、**「USBデバッグ」を ON** にする。
5. PC と MeePet（背面 USB-C ポート）を **データ通信対応ケーブル** で接続し、エクスプローラー（MTP）で `MeePet\内部共有ストレージ\Download` に以下をコピーする。
   - `hey-muse.apk`
   - `KISS Launcher` の APK
6. MeePet の虫眼鏡検索 → **「ファイル」** から `Download` 内の 2 つの APK をインストール。
7. 虫眼鏡検索 → **「ホームアプリ」**（デフォルトアプリ）を純正ホームから **KISS Launcher** に切り替えて再起動する。
   - これにより純正ホームのロックタスクが外れ、**USBデバッグ許可ポップアップが表示され、`Hey Muse` も正常起動できるようになる**。

> **Tips**: 物理の「戻る」ボタンがないため、作業中は USB キーボードを MeePet の USB-A ポートに挿しておくと `Esc` キーで「戻る」ができて便利。

### 2-3. ADB 接続・権限・常駐設定
USB デバッグ許可ポップアップで「常に許可」を押したあと、PC から以下を実行する。

```powershell
$adb = "C:\Users\ask20\AppData\Local\Android\Sdk\platform-tools\adb.exe"

# 接続確認
& $adb devices -l

# 必要な権限・常駐設定
& $adb shell "appops set io.github.pgodlews.heymuse SYSTEM_ALERT_WINDOW allow"
& $adb shell "dumpsys deviceidle whitelist +io.github.pgodlews.heymuse"
& $adb shell "settings put global stay_on_while_plugged_in 7"
```

### 2-4. SDK トークン設定とペアリング
1. **SDK トークンを Intent で投入**（手打ち不要）:
   ```powershell
   & $adb shell am start -n io.github.pgodlews.heymuse/.MainActivity --es sdk_token "mgst_ここにトークン"
   ```
2. MeePet の **Hey Muse → Settings → Advanced → Pair** をタップ（Bluetooth で `MuseGadgetXXXXXX` として公開）。
3. **紐づけたい Muse アカウント**（今回は専用アカウント）でログインしたスマホ版 Muse アプリを開く。
   - **Settings → Devices → Developer mode** → **Allow community devices** を ON
   - 右上 **`+`（Add Device）** から `MuseGadgetXXXXXX` を選んでペアリング。
   - ※一度ペアリングすれば MeePet 単体（Wi-Fi 経由）で動作するため、スマホが 1 台だけの場合は一時的にサインアウト → ペアリング → 元のアカウントに戻す形で運用可能。

### 2-5. ワイヤレス ADB 化 → 純正 AC アダプター運用へ切替
```powershell
& $adb -s 114862344192690 tcpip 5555
& $adb connect 192.168.10.225:5555
```
接続できたら PC から USB ケーブルを抜き、**純正 AC アダプター（5V/3A 等）** へ繋ぎ替える。

> **注意**: ワイヤレス ADB は MeePet を再起動するとリセットされるため、再起動後に必要になった場合のみ USB で `adb tcpip 5555` を実行する。

---

## 3. カスタムビルドと更新手順（GitHub Actions 方式）

ローカル環境に Go / Android NDK を入れずにビルドするため、`ask2k/hey-muse-portal` の GitHub Actions を使用。

### 3-1. GitHub CLI 認証と push
```powershell
# ブラウザ 127.0.0.1 認証エラーを避けるワンタイムコード方式
gh auth login -h github.com -p https -w

cd C:\Users\ask20\.gemini\antigravity\scratch\hey-muse-portal
git add -A
git commit -m "変更内容"
git push origin muse
```

### 3-2. ビルド成果物の取得とインストール
```powershell
# Actions 実行状況の確認・待機
gh run list -R ask2k/hey-muse-portal --limit 3
gh run watch <RUN_ID> -R ask2k/hey-muse-portal --exit-status

# APK のダウンロード
gh run download <RUN_ID> -R ask2k/hey-muse-portal -D .\apk_out
```

### 3-3. ペアリング情報を保持したまま更新する手順
異なる署名の APK へ入れ替える場合（上書きが `INSTALL_FAILED_UPDATE_INCOMPATIBLE` で弾かれる場合）は、退避→アンインストール→インストール→復元を行う。

```powershell
# 1. バックアップ（debuggable ビルドのみ run-as 可能）
& $adb -s 192.168.10.225:5555 shell "run-as io.github.pgodlews.heymuse cat files/muse/muse.json > /data/local/tmp/muse_bak.json && run-as io.github.pgodlews.heymuse cat shared_prefs/settings.xml > /data/local/tmp/settings_bak.xml"

# 2. 入れ替え
& $adb -s 192.168.10.225:5555 uninstall io.github.pgodlews.heymuse
& $adb -s 192.168.10.225:5555 install -g <新APKパス>

# 3. 復元・権限再付与・起動
& $adb -s 192.168.10.225:5555 shell "run-as io.github.pgodlews.heymuse mkdir -p files/muse shared_prefs && run-as io.github.pgodlews.heymuse cp /data/local/tmp/muse_bak.json files/muse/muse.json && run-as io.github.pgodlews.heymuse cp /data/local/tmp/settings_bak.xml shared_prefs/settings.xml && rm -f /data/local/tmp/muse_bak.json /data/local/tmp/settings_bak.xml && appops set io.github.pgodlews.heymuse SYSTEM_ALERT_WINDOW allow && dumpsys deviceidle whitelist +io.github.pgodlews.heymuse && monkey -p io.github.pgodlews.heymuse -c android.intent.category.LAUNCHER 1"
```

### 3-4. 今回のビルド履歴（`ask2k/hey-muse-portal` / `muse` ブランチ）
1. `56b27e9`（Run `#51821764488`）: ソフトウェアマイクゲイン設定とピーク音量ログを追加
2. `64e97d4`（Run `#51827092723`）: 常時表示ダッシュボード第1弾＋清水町天気＋Yahoo!ニュース＋Muse 予定＋天気・季節エフェクト
3. `cc1ac6f`（Run `#51832803324`）: 添付レイアウト案反映（トークン利用状況・3行ニュース・風速 `m/s`）＋夜間減光＋Haruka 日本語オフライン音声
4. `300c5ac`: Muse ワークスペースパスを `workspace/dashboard/...` 基準に正規化

---

## 4. 実施したカスタマイズ一覧と変更ファイル

| ファイル | 主な変更内容 |
| :--- | :--- |
| `core/heymuse/heymuse.go` | Muse VM のテキストファイルを読む `ReadWorkspaceFile(path)` を追加 |
| `app/src/main/java/io/github/pgodlews/heymuse/DashboardData.kt` | 天気（Open-Meteo、清水町、`m/s` 風速）、Yahoo!ニュース RSS 3ジャンル（主要・エンタメ・スポーツ）、バッテリー状態、Muse `today.md` / `usage.json` 取得とパス正規化 |
| `app/src/main/java/io/github/pgodlews/heymuse/WeatherEffects.kt` | 天気・季節・風速連動アニメーション（雨・雷雨・雪・からっ風・桜・紅葉・星空） |
| `app/src/main/java/io/github/pgodlews/heymuse/HomeScreen.kt` | 新レイアウト実装（左: みゅーず＋トークン利用状況 / 右: 時計・天気・今後1週間の予定 / 下: ニュース3行）、夜間減光オーバーレイ、バッテリー・夜間・天気バッジ |
| `app/src/main/java/io/github/pgodlews/heymuse/MainActivity.kt` | ダッシュボード常時表示（10秒自動バックグラウンド解除）、夜間減光（ハードウェア輝度＋黒ベール、タップで15秒一時復帰） |
| `app/src/main/java/io/github/pgodlews/heymuse/Settings.kt` | MeePet デフォルト `sensitivity=1.0`, `mic_gain=1.0`、天気座標・予定/使用量パス・エフェクト・夜間減光設定 |
| `app/src/main/java/io/github/pgodlews/heymuse/SettingsScreen.kt` | 感度 `High/Max(1.0)`、Mic gain（`1x〜8x`）、Dashboard mode、エフェクト手動切替、夜間減光設定、各種パス＆手動更新ボタン |
| `app/src/main/java/io/github/pgodlews/heymuse/Mic.kt` | ソフトリミッター付きソフトウェアゲイン（`applyGain`）＋ピーク dB ログ |
| `app/src/main/java/io/github/pgodlews/heymuse/Voice.kt` | 同梱 PCM を再生する `sayRawPcm()` を追加 |
| `app/src/main/java/io/github/pgodlews/heymuse/Assistant.kt` | ワークスペース読取ブリッジ、会話終了後の予定・利用状況自動更新、エラー案内を日本語化＋Haruka 音声再生 |
| `app/src/main/res/raw/err_*.pcm` | Haruka 日本語音声（`err_offline.pcm`, `err_pairing.pcm`, `err_unpaired.pcm`） |

### Muse 側へ指示しているデータ形式
- **`workspace/dashboard/today.md`**: 箇条書きで予定・リマインダーを記載
- **`workspace/dashboard/usage.json`**:
  ```json
  {
    "plan_name": "無料プラン",
    "used_percent": 36,
    "reset_date": "12月26日",
    "extra_used_percent": 0,
    "extra_remaining": "残り10億トークン"
  }
  ```

### 主な動作パラメータ
- **Live conversation / Video call 時の無言自動終了**: **45秒**（`Assistant.kt` の `VIDEO_IDLE_MS = 45_000L`）
- **1問1答モード（Live conversation OFF）**: 無発話打ち切り 6秒 / 話し終わり判定 1秒 / 最大録音 60秒
- **データ更新間隔**: 天気 20分 / ニュース 15分 / 予定・トークン 5分（＋オンライン復帰時・会話終了直後・カードタップ時）
- **夜間減光デフォルト**: 23:00〜06:00（標準の暗さ、タップ/会話/設定時は復帰）

---

## 5. つまずいた箇所と原因・対策

| つまずいた現象 | 原因 | 解決策 |
| :--- | :--- | :--- |
| Windows に「USBデバイスが認識されません」／`adb devices` に出ない | ケーブル相性（充電専用ケーブルや USB-C⇄C、ハブ経由） | **USB-A ⇄ USB-C のデータ通信対応ケーブル** で PC 本体ポートへ直挿し |
| `adb devices` が `unauthorized` のままで許可ポップアップが出ない | ①ADB サーバーが常駐していない<br>②MeePet ビルド `1.2.3` の純正ホームによるロックタスクがダイアログをブロック | ①ADB サーバーを常駐起動<br>②MTP 転送で `KISS Launcher` を入れてホーム切替・再起動 → ロックタスク解除後にダイアログ表示 |
| `hey-muse.apk` インストール後に「開く」を押しても起動しない／戻れない | 純正ホームのロックタスク＋MeePet に物理戻るボタンがない | `KISS Launcher` 導入で解決（作業時は USB キーボードの `Esc` も有効） |
| PC の USB 給電中にバッテリーが減る | 常時画面オンで実測 700〜800mA 消費（PC USB 500mA では不足） | ワイヤレス ADB 化（`adb tcpip 5555`）して **純正 AC アダプター** へ切替 |
| 別アカウントで作った `mgst_` トークンの扱い | 実際に紐づく Muse は「ペアリングしたスマホアプリのアカウント」で決まる | 専用アカウントでログインしたスマホ版 Muse アプリからペアリング（完了後は単体動作） |
| 「Hey Muse」が反応しない（タップ会話は OK） | ①当初 `voice_processing=true` で会議用処理が干渉<br>②`12x/16x` 増幅したら逆に `-0.3dB` で音割れ<br>③英語 TTS 学習モデルの標準しきい値が `0.99`（UI 上限 `More=0.7` でも `0.914`）と厳しすぎた | **`voice_processing=false` / `mic_gain=1x` / `sensitivity=1.0`（しきい値 `0.80`）** にして解決 |
| 「I can't reach Muse right now」と英語で返る | ①Muse クラウド VM がスリープ/切断で `websocket: bad handshake`<br>②内蔵 SVOX Pico TTS が英語専用 | ①専用アカウントの Muse を開いて VM 復帰を待つ（＋次回アプリ側で手動再接続対応も可）<br>②固定案内音声を **Haruka 日本語 PCM** に差し替え |
| `git push` 時にブラウザが `127.0.0.1` 接続拒否 | Windows の Git 認証リダイレクトが失敗 | `gh auth login -h github.com -p https -w`（ワンタイムコード認証）で解決 |
| `adb install -r` が `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | 本家 Actions ビルドと自作 Fork ビルドで debug 署名が異なる | `run-as` で `muse.json` と `settings.xml` を退避 → uninstall → install → 復元 |
| `today.md` / `usage.json` が `HTTP 404` | `/fs/raw/` は絶対パス `/home/hatch/...` ではなくホーム相対パス `workspace/dashboard/...` が必要 | パスを `workspace/dashboard/...` に修正し、コード側でも自動正規化を追加 |

---

## 6. 次回やりたいことメモ（見た目＆便利機能の拡張案）

- [ ] **見た目のさらなるブラッシュアップ**（カードデザイン、フォントバランス、キャラ周りの表現、背景壁紙アップロード対応）
- [ ] **オンライン復帰の改善**（`Offline` ピルタップで即再接続、`502/503` 等の HTTP ステータス可視化と起床リトライ）
- [ ] **無音の字幕通知**（`workspace/dashboard/notice.md` またはローカル HTTP サーバー経由で電車遅延・メール新着・伝言をテロップ表示）
- [ ] **Google カレンダー連携**（必要になれば非公開 iCal `.ics` URL を読んで予定と合算）
- [ ] **聞き取り待ち時間の調整**（`VIDEO_IDLE_MS` の 45 秒を好みに合わせて短縮／設定化）
- [ ] **お好みウィジェット**（ゴミ出し日、為替/株価、室内温湿度など）
- [ ] **Muse 依頼での YouTube 縮小再生（ミニプレイヤー）**
  - `workspace/dashboard/media.json`（例: `type`, `video_id`, `title`, `action: play/pause/stop`）を会話終了後に読み込んで、`WebView`（YouTube 埋め込み）のミニプレイヤーで再生・停止
  - 事前に MeePet の `Android System WebView` バージョンを ADB で確認する
  - 音声干渉対策：大きめの「⏸ 停止」ボタン配置、ウェイクワード反応時・通話中は自動一時停止／ミュート
  - （代替案：改造なしで検索・連続再生したい場合は NewPipe のポップアップ再生を重ねる）
- [ ] **音楽サブスクの再生連携**
  - **Spotify**: Google Play 非依存で動きやすく、Spotify Connect や Muse 経由の API 制御と相性が良い
  - **YouTube Music**: 上記 YouTube ミニプレイヤー / `WebView` の延長で再生しやすい
  - **Apple Music / Amazon Music**: 公式アプリは Play サービス依存・認証負荷があるため実機検証が必要
