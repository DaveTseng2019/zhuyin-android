# 注音輸入法（Android）

自用的 Android 注音輸入法，目標機型 Galaxy A52s（Android 14）。
有「大千」與「許氏」兩種鍵盤。字典與按鍵對照表取自 Kindle 專案 `koreader-zhuyin`。

- 套件名稱：`local.zhuyin.ime`
- 語言：Kotlin。沒有第三方函式庫。
- minSdk 26，compileSdk 與 targetSdk 36。
- 沒有 INTERNET 權限（AndroidManifest 沒有任何 `uses-permission`）。
- 輸入內容不寫進 log。debug 版另外輸出「按鍵名稱與座標」（標籤 `ZhuyinKeys`），給測試腳本用。

## 功能

- 大千（標準注音）與許氏（QWERTY 對應）兩種鍵盤。在設定頁切換。
- 連打：一個字的注音打完後，直接打下一個字的第一個音，前一個字自動送出第一個候選字。
- 候選列：可左右滑動；右邊的按鈕展開成整頁候選字。
- 符號頁：數字、全形標點、括號、常用半形符號。
- 空白鍵選第一個候選字。沒有組字時輸入空白。
- 退格：組字中刪一個音；沒有組字時刪前一個字元。
- Enter 依輸入框的設定顯示「搜尋／傳送／前往／下一個／完成」或「換行」。
- 密碼框與數字框：直接開符號頁，停用注音。
- 🌐 鍵切換到上一個輸入法，長按開輸入法選單。
- 深色模式、橫向、手勢導覽列（邊緣到邊緣）。

## 建置

需要 JDK 21 與 Android SDK（platform 36、build-tools）。`local.properties` 寫 `sdk.dir=...`（已列入 .gitignore）。

```
gradlew.bat assembleDebug
gradlew.bat testDebugUnitTest
```

APK 在 `app/build/outputs/apk/debug/app-debug.apk`。

AGP 9.3.1 內建 Kotlin 支援，不需要另外套用 kotlin 外掛（實測可建置）。

## 安裝與啟用

```
adb -s <序號> install -r app\build\outputs\apk\debug\app-debug.apk
```

然後打開「注音」App：

1. 按「啟用輸入法」，在系統設定打開「注音」。
2. 按「切換輸入法」，選「注音」。
3. 選大千或許氏。
4. 在設定頁下方的試打欄位試打。

字典（`dict.txt`）可用 `node tools/gen-dict.mjs <koreader-zhuyin 資料夾>` 重新產生。

## 測試

### 單元測試（19 項）

`EngineTest` 17 項（組字規則、退格、空白、許氏顯示規則等）。
`KindleCompareTest` 2 項：與 Kindle 專案的 `common.convert` 逐項比對，大千與許氏各一項。

比對步驟（需要 WSL 與 luajit，不會修改 koreader-zhuyin）：

```
wsl --cd <輸出資料夾> -- luajit <本專案>/tools/kindle-compare.lua <koreader-zhuyin 資料夾> .
```

它寫出 `kindle-dachen.txt` 與 `kindle-hsu.txt`。`KindleCompareTest` 從環境變數
`ZHUYIN_COMPARE_DIR`（預設 `C:/_NoBak/zhuyin-android`）讀這兩個檔，找不到就跳過。

### 模擬器點按測試

`tests/device/run.ps1`，只用 adb，每個 adb 指令都帶 `-s <模擬器序號>`，不會碰實體手機。

```
powershell -File tests\device\run.ps1 [-Keyboards dachen,hsu]
```

前置條件：

- 模擬器已啟動（Android 14，google_apis x86_64，Pixel 6 解析度），debug APK 已安裝。
- 已產生 Kindle 比對檔（上一節），測試用它當標準答案。
- 結果寫在 `C:\_NoBak\zhuyin-android\result.txt`，截圖在 `C:\_NoBak\zhuyin-android\shots\`。

測試項目（大千與許氏各跑一次）：連打「你好」、點第 3 個候選字、滑動候選列再點、展開候選頁再點、
組字中退格與無組字退格、組字中換輸入框、組字中移動游標、符號頁（數字、逗號、句號、長按）、
🌐 切換輸入法再切回、密碼框／數字框／搜尋框（Enter）、深色模式與橫向截圖，以及另一個 App（系統設定的搜尋框）。

座標來自 debug 版的 log（鍵名與座標），測試不寫死座標。
測試失敗要照實寫進 `result.txt`，不要為了通過而改測試。

## 已知限制

- 只有單字候選，沒有詞組、沒有智慧選字、沒有學習。
- 許氏鍵盤組字中的注音顯示是啟發式：同一個按鍵序列有多種讀法時，顯示「最像完整音節、候選字最多」的那一種。
  實際送出的字不受影響。
- 組字中按 Enter：第一下先送出第一個候選字，第二下才執行 Enter 動作。
- 注音只顯示在候選列，不放進輸入框（避免輸入框失焦後殘留）。因此某些 App 看不到「底線組字」。
- 橫向時按鍵高度 40 dp（直向 52 dp），為了讓編輯區留得下。
- 只在 API 34 的模擬器驗證。API 35 以上的邊緣到邊緣行為依 targetSdk 36 的規則寫，沒有實機驗證。
- 沒有實機測試（本次工作限制：不安裝到實體手機）。
- 沒有簽署的 release 版本；只有 debug APK。

## 授權與來源

字典資料來自 McBopomofo（MIT）。詳見 `NOTICE`。
