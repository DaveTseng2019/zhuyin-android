# 我的注音（Android 注音輸入法）

自用的 Android 注音輸入法，目標機型 Galaxy A52s（Android 14）。App 與輸入法清單裡的名稱是「我的注音」。
有「大千」與「許氏」兩種鍵盤。字典與按鍵對照表取自 Kindle 專案 `koreader-zhuyin`。

- 套件名稱：`local.zhuyin.ime`（沒有改名，所以可以直接更新已安裝的版本）
- 版本：0.2.0（versionCode 2）
- 語言：Kotlin。沒有第三方函式庫。
- minSdk 26，compileSdk 與 targetSdk 36。
- 沒有 INTERNET 權限（AndroidManifest 沒有任何 `uses-permission`）。
- 輸入內容不寫進 log。debug 版另外輸出「按鍵名稱與座標」（標籤 `ZhuyinKeys`），給測試腳本用。

## 功能

- 大千（標準注音）與許氏（QWERTY 對應）兩種鍵盤。在設定頁切換。
- 連打：一個字的注音打完後，直接打下一個字的第一個音，前一個字自動送出第一個候選字。
- 兩指連打：手指重疊時，先按的鍵先送出（後按的手指先放開也一樣）。
- 輸入框被 App 重設連線（`restartInput`）時，保留組字中的注音與目前的頁面。
- 候選列：可左右滑動；右邊的按鈕展開成整頁候選字。
- 許氏鍵面顯示（設定頁，只在選許氏時可選）：「注音符號（角落標字母）」（預設）或「只顯示英文字母」。
  後者只畫小寫字母（24 sp、置中），不畫注音與聲調；`q` 鍵仍是停用的樣子。輸入規則與按鍵位置不變。
  改了設定之後，下一次開啟鍵盤就生效。
- 符號頁：數字、全形標點、括號、常用半形符號。
- 數字版面：大按鍵（28 sp），全部半形。`1 2 3 ⌫`、`4 5 6 -`（長按 `+`）、`7 8 9 /`（長按 `*`）、
  `. 0 , :`（長按 `%` `#` `=`），最下列是注音、符號、🌐、空白、Enter。
- 大千、許氏與符號頁的功能列有「123」鍵（在「符號」右邊）進數字版面。組字中按「123」或「符號」，先送出第一個候選字。
- 空白鍵選第一個候選字。沒有組字時輸入空白。
- 退格：組字中刪一個音；沒有組字時刪前一個字元。
- Enter 依輸入框的設定顯示「搜尋／傳送／前往／下一個／完成」或「換行」。
- 數字、電話、日期欄位與數字密碼欄位：直接開數字版面。一般文字密碼欄位：直接開符號頁。密碼欄位停用注音。
- 🌐 鍵切換到上一個輸入法，長按開輸入法選單。
- 深色模式、橫向、手勢導覽列（邊緣到邊緣）。

## 建置

需要 JDK 21 與 Android SDK（platform 36、build-tools）。`local.properties` 寫 `sdk.dir=...`（已列入 .gitignore）。

```
gradlew.bat assembleDebug
gradlew.bat testDebugUnitTest
```

APK 在 `app/build/outputs/apk/debug/app-debug.apk`。

release 版：

```
gradlew.bat assembleRelease
```

APK 在 `app/build/outputs/apk/release/app-release.apk`。它用本機的 debug keystore（`~/.android/debug.keystore`，
AGP 的 `signingConfigs.debug`）簽章，所以可以直接安裝，但這不是上架用的金鑰。`debuggable` 是 false，
不會輸出按鍵座標與狀態 log，也沒有 debug 版的測試用選項。裝到手機請用這一版。

檢查簽章與權限：

```
apksigner verify --verbose --print-certs app-release.apk
aapt2 dump badging app-release.apk     （不應有 uses-permission 與 application-debuggable）
```

AGP 9.3.1 內建 Kotlin 支援，不需要另外套用 kotlin 外掛（實測可建置）。

## 安裝與啟用

```
adb -s <序號> install -r app\build\outputs\apk\debug\app-debug.apk
```

然後打開「我的注音」App：

1. 按「開啟輸入法設定」，在系統設定打開「我的注音」。
2. 按「切換輸入法」，選「我的注音」。
3. 選大千或許氏。選許氏時，可再選鍵面顯示（注音符號或只顯示英文字母）。
4. 在設定頁下方的試打欄位試打。

字典（`dict.txt`）可用 `node tools/gen-dict.mjs <koreader-zhuyin 資料夾>` 重新產生。

## 測試

### 單元測試（54 項）

- `EngineTest` 17 項：組字規則、退格、空白、許氏顯示規則等。
- `KindleCompareTest` 2 項：與 Kindle 專案的 `common.convert` 逐項比對，大千與許氏各一項。
- `PressOrderTest` 10 項：多指同時按時，哪些鍵依什麼順序送出（兩指、三指、長按中再按另一鍵）。
- `CursorTrackerTest` 7 項：組字中游標位置的判斷，含「退格後馬上打字，遲到的游標事件」。
- `LayoutsTest` 18 項：數字版面的鍵與長按、全部半形、123 鍵的位置、許氏只顯示字母版面（沒有注音與聲調、位置不變）、依輸入框類型開哪一頁。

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
🌐 切換輸入法再切回、密碼框／數字框（開數字版面）／搜尋框（Enter）、「123」鍵與數字版面（輸入 12.5、組字中按 123 先送出字、長按 `-` 得 `+`、與符號頁互換）、
深色模式與橫向截圖，以及另一個 App（系統設定的搜尋框）。許氏另跑一組：設定頁「許氏鍵面顯示」選只顯示字母後打「你好」、點候選字，再切回注音符號。

座標來自 debug 版的 log（鍵名與座標），測試不寫死座標。
測試失敗要照實寫進 `result.txt`，不要為了通過而改測試。

審查後修正的專項測試：

```
powershell -File tests\device\fixes.ps1 [-Label before|after] [-Only 1,2,3,4] [-AppendTo <result.txt>]
```

1. 兩指、三指重疊：用 `adb root` 加 `sendevent` 送真的多點觸控（裝置節點 `/dev/input/event2`，是這個模擬器映像主螢幕的觸控）。
   先按的鍵要先送出。
2. 輸入框重設：debug 版設定頁有測試用核取方塊（也可用 `am start --ez restart_input true` 預先勾選），
   試打框每次文字改變就呼叫 `restartInput()`。連打「你好」、符號頁連續輸入「1,2」都要正確。
   另在模擬器的 Chrome 網頁輸入框（`data:` 網址）連打「你好」。
3. 退格後馬上打字：同一個 `adb shell` 指令裡連續 `input tap`，重複 10 次。
4. 聲調符號與狀態列圖示的截圖（用眼睛看）。

顯示密度測試：`tests\device\density480.ps1`。把模擬器改成 `wm density 480`（A52s 的設定，螢幕寬 360 dp），
大千、許氏（兩種鍵面）、符號頁、數字版面各截一張，並讀 debug log 裡的 `clip` 行（標字比按鍵寬、縮到最小字級仍放不下的鍵）。
結束時一定 `wm density reset`。截圖在 `C:\_NoBak\zhuyin-android\shots\d480-*.png`。

更新測試：`tests\device\release-update.ps1 -Old <0.1.0 的 release APK> -New <0.2.0 的 release APK>`。
先裝舊版、選許氏，再用 `install -r` 更新，確認版本、鍵盤選擇、輸入法啟用與選用都還在。
簽章相同（同一把 debug keystore）才能這樣更新。這個腳本會把模擬器上的 debug 版換成 release 版。

release 版的冒煙測試：`tests\device\release-smoke.ps1`（先用 `-Record` 在 debug 版記下按鍵座標，
再用 `-Apk` 測 release 版：可以打字、沒有 ZhuyinKeys log、沒有測試用選項、沒有 DEBUGGABLE 與 INTERNET）。

## 已知限制

- 只有單字候選，沒有詞組、沒有智慧選字、沒有學習。
- 許氏鍵盤組字中的注音顯示是啟發式：同一個按鍵序列有多種讀法時，顯示「最像完整音節、候選字最多」的那一種。
  實際送出的字不受影響。
- 組字中按 Enter：第一下先送出第一個候選字，第二下才執行 Enter 動作。
- 注音只顯示在候選列，不放進輸入框（避免輸入框失焦後殘留）。因此某些 App 看不到「底線組字」。
- 橫向時按鍵高度 40 dp（直向 52 dp），為了讓編輯區留得下。
- 只在 API 34 的模擬器驗證。API 35 以上的邊緣到邊緣行為依 targetSdk 36 的規則寫，沒有實機驗證。
- 沒有實機測試（本次工作限制：不安裝到實體手機）。實機的多點觸控（手指重疊的真實時間）沒有測，只用 `sendevent` 在模擬器送過。
- release 版用 debug keystore 簽章，不能拿去上架。
- 「退格後馬上打字」的游標競爭，在修正前的模擬器測試沒有重現（10 次都對）。修正靠邏輯與單元測試（`CursorTrackerTest`）保證，沒有模擬器上的失敗證據。
- Chrome 網頁輸入框在修正前就能連打「你好」，所以 Chrome 沒有重現輸入框重設的問題；重現靠 debug 版的試打框。
- 聲調符號是字型的字形放大 1.6 倍；字形本身很小，放大後仍比注音符號小。

## 授權與來源

字典資料來自 McBopomofo（MIT）。詳見 `NOTICE`。
