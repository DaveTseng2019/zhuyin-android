# 我的注音（Android 注音輸入法）

個人用的 Android 注音輸入法，在 Galaxy A52s（Android 14）上實際使用。App 與輸入法清單裡的名稱是「我的注音」。
有「大千」與「許氏」兩種鍵盤。字典與按鍵對照表取自 Kindle 專案 [koreader-zhuyin](https://github.com/DaveTseng2019/koreader-zhuyin)。
沒有上架 Google Play，要自己建置安裝。

- 套件名稱：`local.zhuyin.ime`（沒有改名，所以可以直接更新已安裝的版本）
- 版本：0.4.0（versionCode 5）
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
- 關聯詞（0.3.0）：選好一個字之後，候選列接著顯示可能的下一個字或詞（打「今」再選「天」，接著出現「的 在 是 有 會 能 氣…」）。
  - 看最後最多 3 個字，長的詞先，再看較短的；最多 60 個。資料 `assoc.txt` 來自 McBopomofo 的詞庫，約 900 KB，進程啟動後在背景載入一次，載入前打字照常、沒有關聯詞。
  - 關聯詞的第一個**不畫底色**（底色代表「空白鍵會選它」）。空白鍵在這時是輸入空白，並結束關聯詞。
  - 點關聯詞：送出並接著顯示新的關聯詞，可以連點。打注音鍵：開始組字，組字時候選列顯示候選字；組字中退格到空，關聯詞回來。
  - 退格、Enter、標點、符號與數字、長按輸入、換頁、🌐、游標被移動或選取文字、換輸入框、鍵盤收起：結束關聯詞。密碼框沒有關聯詞。
  - 展開頁可以放不同寬度的詞（單字仍是一格）。點任何一個字或詞之後，展開頁都會收起。
  - 設定頁的核取方塊「顯示關聯詞」，預設開啟，下次開啟鍵盤時生效。
  - 選字方式維持左右滑動與展開頁（沒有改成 Kindle 版的「…」換下一批；2026-12-17 使用者確認）。
- 設定齒輪（0.3.1）：候選列空白時（沒有組字、沒有候選字或關聯詞），最左邊有一個齒輪；點它會收起鍵盤並開啟設定頁，
  在那裡改選大千或許氏，回到任何 App 的輸入框就是新的鍵盤。有組字或關聯詞時不顯示，也不能點；密碼框也有齒輪。
- 中英切換（0.4.0）：功能列的「中英」鍵（在 🌐 右邊）在注音頁與英文頁之間切換。
  - 狀態顯示：鍵上同時有「中」與「英」，目前的語言大、粗體、藍色（強調色），下面有一條線；另一個小、灰色。
    英文頁的空白鍵寫「space」，注音頁寫「空白」。符號頁與數字版面回去的鍵寫目前語言：「ㄅㄆ」／「注音」或「ABC」。
  - 英文頁：QWERTY 26 個字母（大千與許氏都用同一個英文頁），直接送出，沒有組字、沒有候選字與關聯詞。
    `,`（長按 `?`）、`.`（長按 `!`），都是半形。
  - Shift（⇧）：按一下變「⬆」，只有下一個字母大寫；再按一下變「⇪」，一直大寫；再按一下回到小寫。逗號、句號不會用掉「⬆」。
  - 組字中按「中英」：先送出第一個候選字，再切到英文。
  - 記住上次選的語言：換輸入框、收起鍵盤、重開手機之後，一般文字框仍開上次的語言。
  - 密碼框直接開英文頁，「中英」鍵變灰、不能切到注音。電子郵件與網址欄位也直接開英文頁（可以切回注音），
    而且不會改掉「上次選的語言」。
- 符號頁：數字、全形標點、括號、常用半形符號。
- 數字版面：大按鍵（28 sp），全部半形。`1 2 3 ⌫`、`4 5 6 -`（長按 `+`）、`7 8 9 /`（長按 `*`）、
  `. 0 , :`（長按 `%` `#` `=`），最下列是注音、符號、🌐、空白、Enter。
- 大千、許氏與符號頁的功能列有「123」鍵（在「符號」右邊）進數字版面。組字中按「123」或「符號」，先送出第一個候選字。
- 空白鍵選第一個候選字。沒有組字時輸入空白。
- 退格：組字中刪一個音；沒有組字時刪前一個字元。
- Enter 依輸入框的設定顯示「搜尋／傳送／前往／下一個／完成」或「換行」。
- 數字、電話、日期欄位與數字密碼欄位：直接開數字版面。一般文字密碼欄位：直接開英文頁。密碼欄位停用注音。
- 🌐 鍵切換到上一個輸入法，長按開輸入法選單。（打英文用「中英」鍵就好，不必切換輸入法。）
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
`koreader-zhuyin` 的 repo：https://github.com/DaveTseng2019/koreader-zhuyin 。
`dict.txt` 已經放在 repo 裡，所以建置與安裝不需要它。
只有「重新產生字典」與 `KindleCompareTest`（找不到比對檔就跳過）需要它。
關聯詞資料（`assoc.txt`）可用 `node tools/gen-assoc.mjs <phrase.occ>` 重新產生。輸入檔是 McBopomofo
commit `77dd797f…` 的 `Source/Data/phrase.occ`，工具會檢查它的 SHA256，不符就失敗。

## 測試

### 單元測試（76 項）

- `AssocTest` 15 項：關聯詞查詢（今→天；今天→的 在 是 有 會 能 氣；臺→灣 北；雜訊規則；生日→快樂；沒有資料的字；點選後接著查；context 只留 3 字；沒有重複；擴充區漢字；資料未載入或關閉時不當掉）。
- `PageGridTest` 7 項：展開頁排版的純函式（單字是原本的格線、寬的詞換行、點選判斷用同一份結果、欄數公式）。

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
  這是作者電腦上的輸出資料夾，改 `tests\device\lib.ps1` 的 `$script:Out` 就能換位置。

測試項目（大千與許氏各跑一次）：連打「你好」、點第 3 個候選字、滑動候選列再點、展開候選頁再點、
組字中退格與無組字退格、組字中換輸入框、組字中移動游標、符號頁（數字、逗號、句號、長按）、
🌐 切換輸入法再切回、密碼框／數字框（開數字版面）／搜尋框（Enter）、「123」鍵與數字版面（輸入 12.5、組字中按 123 先送出字、長按 `-` 得 `+`、與符號頁互換）、
深色模式與橫向截圖，以及另一個 App（系統設定的搜尋框）。許氏另跑一組：設定頁「許氏鍵面顯示」選只顯示字母後打「你好」、點候選字，再切回注音符號。

0.3.0 加的關聯詞測試（每種鍵盤各一次，`-AssocOnly` 只跑這一組和量測）：
空白選字後出現關聯詞並點第一個（你→你們）；連點三次關聯詞再馬上打注音（同一個 shell，與慢速結果比對）；
有關聯詞時按空白與退格；打「今」「天」不點選（自動送出）後第一個關聯詞是「的」；組字中退格到空後關聯詞回來；
展開頁點第一列第 3 個與第二列第 1 個詞（座標來自 log，預期字來自 `assoc.txt`），之後頁面收起、鍵盤回來；
移動游標、換輸入框（含密碼框、數字框）後關聯詞消失；標點、搜尋框 Enter、「123」後關聯詞消失；
`restartInput` 開啟時連點三次；設定關閉再打開；Chrome 網頁輸入框打「你」點「們」再打「好」。
另外量測背景載入 `assoc.txt` 的毫秒數與一次 lookup 的毫秒數（debug log 的 `assoc load`、`assoc lookup`），超過 16 ms 算失敗。
debug log 的 `cands …` 行最後多了 ` assoc=0|1`（1＝候選列顯示的是關聯詞）；展開頁開啟時另輸出 `pitem` 行（每個項目的座標與佔幾欄）。
截圖：`tests\device\assoc-shots.ps1`（候選列淺色、深色、density 480、展開頁、設定頁新選項）。

0.3.1 加的齒輪測試（每種鍵盤各一次，`-GearOnly` 只跑這一組）：候選列空白時 log 有齒輪座標（`cands …` 行最後多了 ` gear=x,y`，沒有齒輪時 `gear=-1,-1`）；
組字中與有關聯詞時沒有齒輪，點那個位置不會開設定頁（最上層 Activity 仍是原 App、鍵盤還在）；密碼框有齒輪；
在另一個 App（系統設定的搜尋框）與 Chrome 網頁輸入框點齒輪，最上層是 `SettingsActivity`、鍵盤已收起；
在設定頁改選另一種鍵盤，回到試打框與另一個 App 的輸入框都是新的鍵盤，可以打出「你」。
截圖：`tests\device\gear-shots.ps1`（空白候選列的齒輪：淺色、深色、density 480，另存放大 2 倍的裁切圖 `gear-*-bar.png`）。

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

更新測試：`tests\device\release-update.ps1 -Old <舊版 release APK> -New <新版 release APK>`（預設 0.3.0/3 更新成 0.3.1/4；
版本字串用 `-OldVersion`、`-NewVersion` 改，0.2.0 更新成 0.3.0 也可以）。
先裝舊版、選許氏，再用 `install -r` 更新，確認版本、鍵盤選擇、輸入法啟用與選用都還在，「顯示關聯詞」預設開啟。
簽章相同（同一把 debug keystore）才能這樣更新。這個腳本會把模擬器上的 debug 版換成 release 版。

release 版的冒煙測試：`tests\device\release-smoke.ps1`（先用 `-Record` 在 debug 版記下按鍵座標，
再用 `-Apk` 測 release 版：可以打字、沒有 ZhuyinKeys log、沒有測試用選項、沒有 DEBUGGABLE 與 INTERNET）。

## 已知限制

- 打字時一次選一個字（和 Kindle 版相同），沒有整句自動選字、沒有學習。選字後有關聯詞（上面的功能一節）。
- 關聯詞只看字面（最後 3 個字），不看前後文，順序是詞庫的詞頻；詞庫是 McBopomofo 的，不含新詞。
- 關聯詞的 lookup 時間只在模擬器量過（見測試一節），A52s 實機沒有量。
- 許氏鍵盤組字中的注音顯示是啟發式：同一個按鍵序列有多種讀法時，顯示「最像完整音節、候選字最多」的那一種。
  實際送出的字不受影響。
- 組字中按 Enter：第一下先送出第一個候選字，第二下才執行 Enter 動作。
- 注音只顯示在候選列，不放進輸入框（避免輸入框失焦後殘留）。因此某些 App 看不到「底線組字」。
- 橫向時按鍵高度 40 dp（直向 52 dp），為了讓編輯區留得下。
- 只在 API 34 的模擬器驗證。API 35 以上的邊緣到邊緣行為依 targetSdk 36 的規則寫，沒有實機驗證。
- 自動測試只在模擬器跑。實機（Galaxy A52s）是人工試用：打字、候選字、許氏字母鍵面、數字版面、關聯詞、齒輪都正常。
  實機的多點觸控（手指重疊的真實時間）沒有專門測，只用 `sendevent` 在模擬器送過。
- release 版用 debug keystore 簽章，不能拿去上架。
- 「退格後馬上打字」的游標競爭，在修正前的模擬器測試沒有重現（10 次都對）。修正靠邏輯與單元測試（`CursorTrackerTest`）保證，沒有模擬器上的失敗證據。
- Chrome 網頁輸入框在修正前就能連打「你好」，所以 Chrome 沒有重現輸入框重設的問題；重現靠 debug 版的試打框。
- 聲調符號是字型的字形放大 1.6 倍；字形本身很小，放大後仍比注音符號小。

## 授權與來源

本專案的程式碼以 MIT 授權釋出，見 `LICENSE`。
字典與關聯詞資料來自 McBopomofo（MIT）。詳見 `NOTICE`。
