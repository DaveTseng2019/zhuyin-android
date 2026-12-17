# Android 注音輸入法：計劃

狀態：2026-12-17 寫好計劃，尚未動工。使用者說「開始做」之後，從第 1 項開始。

## 目標
Galaxy A52s（SM-A528B，Android 14）上的注音輸入法，在 LINE、瀏覽器等所有 App 都能用。
字典與大千、許氏按鍵對照沿用 `C:\Learning\koreader-zhuyin`（Kindle 版）。

## 第一版的內容
- 大千與許氏兩種鍵盤，在設定頁切換。
- 鍵盤上方有一排大的候選字，直接點選。一排放不下時可以左右滑動，也可以展開成整頁。
- 空白鍵＝選第一個候選字。沒有在組字時＝輸入空白。
- 打完一個音，直接打下一個音，前一個字自動用第一個候選字送出（和 Kindle 版相同）。
- 退格、Enter、逗號、句號、數字與符號頁。
- 🌐 鍵切回手機原本的鍵盤（用來打英文）。長按 🌐 開啟系統的輸入法選單。
- 不要求網路權限，不記錄輸入內容。

## 第一版不做
- **詞彙與自動選字**：和 Kindle 版一樣，一次選一個字。McBopomofo 的 `phrase.occ` 有詞彙資料，第二版可以加。
- 英文鍵盤、語音輸入、滑動輸入、記住常用字、雲端同步。
- 上架 Google Play、公開 repo。

## 設計
- 位置 `C:\Learning\zhuyin-android`，本機 git repo，不 push。套件名稱 `local.zhuyin.ime`。
- Kotlin，只用 Android 內建 API，不加第三方函式庫。minSdk 26、compileSdk 與 targetSdk 36。
- 檔案分工：
  - `Engine.kt`：組字與查字，純 Kotlin，不依賴 Android，可以在電腦上跑單元測試。
  - `Layouts.kt`：大千、許氏、符號頁的按鍵表。
  - `KeyboardView.kt`：用 Canvas 畫鍵盤，處理點按與長按。
  - `CandidateBar.kt`：候選列與展開頁。
  - `ZhuyinService.kt`：`InputMethodService`。用 `setComposingText` 顯示組字中的注音，用 `commitText` 送出。
  - `SettingsActivity.kt`：開啟輸入法設定、切換輸入法、選鍵盤、一個試打框。
- 字典：`tools/gen-dict.mjs` 讀 Kindle 版的 `patches/zhuyin/data.lua`，產生 `assets/dict.txt`（每行：注音、Tab、候選字）。檔頭註明來源 commit。
- 組字規則（照 `common.lua` 的 `convert`）：
  - 緩衝區存按鍵碼字串。大千一鍵一個符號，許氏一個字母可能是兩個符號，所以用按鍵碼查表，不拆聲母與韻母。
  - 同一組按鍵碼對到多個讀音時，合併候選字，注音符號本身排到最後。
  - 新按鍵接上去，仍是某個讀音的開頭：繼續組字。不是開頭：先送出第一個候選字，再從新按鍵開始。沒有候選字可送時，忽略新按鍵。
- 尺寸：候選列高 52dp、每個字最少 48dp 寬、字級 26sp。按鍵高 52dp。支援深色模式。
- 授權：NOTICE 放 McBopomofo 的 MIT 授權。程式重新寫，不複製 KOReader 的程式碼。

## 環境（2026-12-17 查過）
- 有：JDK 21、Android SDK（platform 36、build-tools 36.0.0 與 37.0.0）、adb、Gradle 9.5.0 與 AGP 9.3.1 的快取。C 槽剩 343 GB。
- 沒有：Android 模擬器與系統映像，要下載。`sdkmanager` 新版語法用斜線，例如 `system-images/android-34/google_apis/x86_64`（見記憶 `android-sdk-cli-setup`）。
- 還沒確認：AGP 9.3.1 內建的 Kotlin 能不能直接用；模擬器能不能用這台電腦的硬體加速。第 1、2 項會驗證。

## 工作清單

| # | 工作 | 模型與理由 | 驗收 | 先做 |
|---|---|---|---|---|
| 1 | 裝模擬器與 Android 14 映像，建立測試機 | Sonnet：步驟明確 | `adb devices` 看得到，開機完成 | 無 |
| 2 | **實驗**：只有一個「ㄅ」鍵的最小輸入法 | Sonnet：標準做法 | `adb shell ime set` 成功，點鍵後試打框讀回「ㄅ」 | 1 |
| 3 | 字典產生工具與 `Engine.kt` | Sonnet：規格已定 | 兩種鍵盤的單元測試通過；所有讀音的候選字與 Kindle 版 `common.convert` 的結果逐項相同 | 無 |
| 4 | 鍵盤、候選列、符號頁、設定頁 | Sonnet：設計已定 | 建置成功，模擬器截圖看得到兩種鍵盤 | 2、3 |
| 5 | 模擬器點按測試 | Sonnet：照清單跑 | 下面的測試清單全部通過 | 4 |
| 6 | 審查程式、截圖與結果 | Opus：判斷品質 | 沒有未解決的問題 | 5 |
| 7 | 裝到 A52s | Sonnet：步驟明確 | `adb install` 成功，輸入法清單看得到 | 6、手機接上 USB |
| 8 | 實機試用 | 使用者 | 在 LINE 輸入框打字正常、候選字好點 | 7 |

第 2 項失敗就停下來報告，不繼續做第 4 項。

### 測試清單（第 5 項）
大千與許氏各做一次，用 `adb shell input tap` 點按，用 `uiautomator dump` 讀回文字：
1. 打「你好」，中間不選字。
2. 點第 3 個候選字。
3. 滑動候選列之後再點。
4. 展開候選頁之後再點。
5. 組字到一半按退格；沒有組字時按退格刪掉前一個字。
6. 組字到一半切到別的輸入框：不留下殘字，也不當掉。
7. 符號頁輸入數字、逗號、句號。
8. 🌐 切到另一個輸入法再切回來。
9. 密碼框、搜尋框（Enter 變成搜尋）。
10. 橫向與深色模式截圖。

## 要使用者做的事
1. 說「開始做」。
2. Herdr 分頁跳出信任資料夾的視窗時，按同意。
3. 第 7 項之前：手機開 USB 偵錯並接上電腦。連不上時，再開「3GPP AT」並重開機（見記憶 `samsung-a52s-adb-debloat`）。
4. 第 8 項：在手機的設定裡啟用輸入法。Android 會跳出「可能會收集輸入的文字」警告，這是所有第三方輸入法都會有的標準警告。

## 還原
手機上移除這個 App，系統就會用回原本的鍵盤。
