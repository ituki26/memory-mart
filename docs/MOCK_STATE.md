# マーケット版モックアップ M1

「入店する」からマーケットのホームに進む。投稿といいねはプロセス内のサンプルデータで、プロセスの終了で初期状態に戻る。入店画面のログインと新規登録の導線は従来どおり。

## 変更ファイル

- `data/model/MarketPost.kt` に `Seller` と `MarketPost` を定義。
- `data/repository/PostRepository.kt` と `InMemoryPostRepository.kt` に投稿の状態、購読、いいね、更新を実装。
- `data/sample/SamplePosts.kt` に投稿者と架空の記憶を収録し、サンプルリポジトリの公式20件・SOLD OUT 2件と合成。
- `data/AppGraph.kt` でインメモリの投稿リポジトリと対話プロバイダを共有。
- `data/dialogue/RecordedDialogueProvider.kt` に記録の取得元を渡せるように拡張。
- `domain/MarketMemory.kt` と `TimeAgoFormatter.kt` に記録者名の反映と相対時刻の変換を実装。
- `ui/navigation/Routes.kt`、`MarketNavigation.kt`、`MemoryMartNavHost.kt` に入店先、タブ、既存画面へのルートを追加。
- `ui/market/MainScaffold.kt`、`MarketHomeScreen.kt`、`MarketPostCard.kt`、`MarketIcons.kt`、`MarketStyle.kt` にマーケットの画面と部品を実装。
- `ui/detail/MemoryDetailScreen.kt` と `ui/soldout/SoldOutScreen.kt` に呼び出し元から渡せる戻るボタンの文言を追加。
- `ui/theme/Color.kt` と `res/values/strings.xml` にいいねの赤、タブ、チップ、相対時刻などの文言を追加。

## ルート

| ルート | 画面 |
|---|---|
| `entrance` | 入店画面 |
| `market` | マーケットのナビゲーショングラフ |
| `market/home` | ホーム、開始タブ |
| `market/search` | さがす、M2 |
| `market/notices` | お知らせ、準備中 |
| `market/profile` | マイページ、準備中 |
| `post/new` | 全画面の出品プレースホルダー |
| `memory/{id}?market=true` | マーケットから開く既存の記憶詳細 |
| `dialogue/{id}?market=true` | 既存の対話 |
| `soldout/{id}?market=true` | 既存の SOLD OUT |
| `auth`、`account` | 入店画面の既存の認証・プロフィール |

`market` のクエリ引数は省略可能で、既定値は `false`。棚（`shelf`）、レジ・レシート（`receipt`）、記憶を預ける画面（`write`、`guest-write`、`auth/keep`）、預かり証（`deposit`、`kept/{id}`）のコードとルートは既存の展示体験用に残している。マーケットからの導線はない。

## 投稿リポジトリ

- `currentSeller` は固定の「あなた」。`feed` は投稿といいね済み ID を同時に購読できる `StateFlow<PostFeed>`。
- `observePosts()` は新着順の `Flow<List<MarketPost>>`、`getPost(id)` は単一の投稿。
- `observeLikedIds()` はいいね済み ID の `Flow<Set<String>>`。`toggleLike(postId)` は ID と件数を同時に更新する。
- `refresh()` は約600ms 後に現在の内容を再通知する。

`SamplePosts.kt` の架空の投稿は `UserMemory.toMemory()` で既存の表示形式に変換する。詳細と対話の入口では `MarketPost.toMemory()` で投稿者名を記録者に設定する。対話は公式の固定回答か、架空の `UserMemory` の記録項目から既存の `RecordedDialogueProvider` で回答する。SOLD OUT の投稿は一覧用に題名とカテゴリを持ち、遷移先では既存の `SoldOutItem` を表示する。

## M2 さがす

- `domain/SearchQueryNormalizer.kt` と `PostSearchEngine.kt` で、表記の正規化、AND 検索、候補、キーワード集計、絞り込み、並び替えを行う。記録年月が読み取れない記憶は年月順の末尾側、SOLD OUT はその後に並ぶ。
- `data/repository/SearchHistoryRepository.kt` は初期履歴2件、最大10件のインメモリ履歴を提供する。`AppGraph.kt` で共有し、プロセス終了で初期状態に戻る。
- `ui/market/search/SearchViewModel.kt` は `query`、`mode`（LANDING／SUGGEST／RESULTS）、`filter`、`sort`、`history`、`results`、`focusRequest` を `StateFlow` で公開する。候補・キーワード・いいね済み ID と、仮の条件で件数を計算するための検索一致一覧も保持する。
- `ui/market/search/SearchScreen.kt`、`SearchBrowse.kt`、`SearchControls.kt` に検索欄、各モードの表示、シート、プレビューを置く。絞り込みの下書きはシートを開いている間だけ保持する。画面内のスクロール位置は Compose の保存可能なスクロール状態で保持する。
- `ui/navigation/MarketNavigation.kt` はホームの検索欄をタップしたとき、ホームの `SavedStateHandle` に合図を置いて「さがす」に移動する。検索先がその合図を一度だけ取り出し、ViewModel 経由で入力欄のフォーカスを要求する。タブ切り替えには既存の `saveState`／`restoreState` を使う。`MemoryMartNavHost.kt` は検索結果から開いた詳細と SOLD OUT に戻り先の文言を渡す。
- M1 の `MarketHomeScreen.kt` は検索欄のアクションを受け取る。`MarketPostCard.kt` は検索結果でも共用し、触覚フィードバックはホームで従来どおり有効。`MarketIcons.kt` に戻る・履歴・チェックの図案を追加。`MainScaffold.kt` では適用済みインセットを消費し、検索画面でのキーボード余白の重複を防ぐ。
- `ShelfScreen.kt` の棚札リソースを検索タイルから参照できるようにし、`res/values/strings.xml` に検索画面の文言を追加した。`PostSearchEngineTest.kt` でサンプル検索、候補、集計、順序、SOLD OUT、履歴を確認する。

検索対象は題名、概要、背景、キーワード、気持ち、場所、一緒にいた人、お届け先、カテゴリの日本語名、投稿者表示名、手紙本文。表示用の `Memory.ingredients` と `containsNote` をキーワード・気持ちとして使う。一緒にいた人は架空の投稿の `SamplePosts.record(id)`、または公式の既存の記録済み対話から参照する。SOLD OUT は題名だけが検索対象で、カテゴリが指定された結果からは外れる。

## M3 記憶詳細・コメント・出品者

- `data/model/Comment.kt`、`data/repository/CommentRepository.kt`、`InMemoryCommentRepository.kt` にコメントの読み取り、追加、本人による削除を実装。
- `data/sample/SampleComments.kt` に18件の投稿へのコメントを追加。`SamplePosts.kt` の架空の6人から投稿者を選び、投稿後からサンプル生成時点までの間にコメント時刻を設定する。
- `data/repository/PostRepository.kt`、`InMemoryPostRepository.kt`、`data/AppGraph.kt` で投稿・いいね・コメントのインメモリ状態を共有。
- `domain/CommentText.kt` でコメントの文字数と保存する本文を検証。`domain/RelatedMarketPosts.kt` で関連する記憶の順序、件数、重複を制御。
- `ui/detail/MemoryDetailScreen.kt` にマーケット用の追加領域を設け、`ui/navigation/MemoryMartNavHost.kt` で投稿経由の詳細にだけ渡す。
- `ui/market/MarketDetailComponents.kt`、`MarketCommentsScreen.kt`、`MarketSellerScreen.kt` に詳細の追加部品、コメント画面、出品者ページとプレビューを実装。
- `ui/market/MarketPostCard.kt` のカード、相対時刻の文言、投稿者アイコンを共用。`MarketIcons.kt` にコメントと矢印の図案、`res/values/strings.xml` に表示文言を追加。
- `ui/navigation/Routes.kt`、`MarketDetailNavigation.kt`、`MarketNavigation.kt` でルートを接続。ホームと検索結果からのカード遷移を出品者ページと関連カードでも共用する。同じ詳細ルートが連続するときも履歴に積む。
- `app/src/test/java/jp/ac/memorymart/data/repository/InMemoryCommentRepositoryTest.kt` でサンプルの時系列・件数、いいねとの同期、削除権限、入力制限を確認する。

| ルート | 引数と動作 |
|---|---|
| `post/{postId}/comments?focusInput={focusInput}` | `postId` は投稿ID。省略可能な真偽値 `focusInput` は既定で `false`。詳細の入力欄風のボタンから開くときだけ `true` を渡し、入力欄にフォーカスした後で消費する。 |
| `seller/{sellerId}` | `sellerId` は出品者ID。SOLD OUT を含め、出品者の投稿を新着順で表示する。 |

どちらも下タブの外側に配置する。M1 の詳細・対話・SOLD OUT のルートと、M2 の検索画面の仕様は従来どおり。詳細の拡張には既存の `market=true` を使う。

`AppGraph.comments` が公開する `CommentRepository` の API は以下のとおり。

- `observeComments(postId): Flow<List<Comment>>` は古い順の一覧を通知する。
- `addComment(postId, text): Comment?` は前後の空白を取り除き、現在の投稿者で追加する。追加できたときはスクロール対象を特定できるようコメントを返す。
- `deleteComment(commentId)` は現在の投稿者のコメントだけ削除する。

コメント件数の情報源は `PostFeed` が保持する投稿別コメント一覧の件数。既存の `MarketPost.commentCount` は同じ状態更新で一覧から反映する。いいねの更新も同じ `StateFlow<PostFeed>` を使う。`PostRepository` には `getSeller(id)` を追加し、自分を含む投稿者をIDで引けるようにした。出品者ページでは既存の投稿一覧から対象者の投稿を選ぶ。


## M4 出品フローと端末内写真

| ルート | 画面 |
|---|---|
| `post/new` | 中央の「出品」から開く全画面フォーム。閉じると直前のタブに戻る。 |
| `post/{postId}/complete` | 投稿IDを受け取って出品受付票を表示。発行時にホームまで戻した上で積むため、システムの戻る先はホーム。 |
| `memory/{id}?market=true` | 「記憶を見る」で開く詳細。本人の投稿では最下部から出品を削除できる。 |

- `domain/PostDraft.kt` は文字数制限、必須項目の判定、不要な空白の除去、棚に対応する図案の初期値、重複なしのキーワード、既存の `RecordNumbers.from` での採番、`UserMemory.toMemory()` を利用した投稿変換を担当する。
- `ui/market/post/PostDraftViewModel.kt` はフォームと写真加工状態を `StateFlow` で公開する。撮影先の URI だけを `SavedStateHandle` に保持する。フォームと投稿はプロセス内の状態として扱う。
- `ui/market/post/PostDraftScreen.kt`、`PostDraftFields.kt`、`PostPhotoControls.kt`、`PostShelfControls.kt` は出品フォーム、入力欄、写真シート・サムネイル、棚・図案の選択と各プレビューを実装する。固定文言は `res/values/strings.xml` に置く。
- `data/repository/PostRepository.kt` と `InMemoryPostRepository.kt` に `addPost(post, record)`、`getRecord(id)`、`deletePost(id)` を追加。本人の投稿を追加し、削除時は投稿・コメント・いいね・対話用の記録を同じ状態更新で削除してから写真ファイルも削除する。コメントは共通の `PostFeed` を参照する。
- `data/AppGraph.kt` は新規出品の対話に `getRecord(id)` を使う。`ui/navigation/MarketNavigation.kt` は検索の同伴者項目でも同じ記録を参照する。`MainScaffold.kt` は従来の出品プレースホルダーを外した。
- `ui/navigation/MarketPostNavigation.kt`、`MemoryMartNavHost.kt`、`Routes.kt`、`MarketDetailNavigation.kt` がルート、削除確認と通知をつなぐ。`MarketHomeScreen.kt` は出品完了後にカテゴリ選択を解除してフィードとヘッダーを先頭に戻す。
- 当時の受付票画面（現在の `ui/listingreceipt/ListingReceiptScreen.kt`）に既定値付きの `viewLabelRes`、`restartLabelRes` を追加した。マーケットでは「記憶を見る」「ホームに戻る」を渡し、伝票番号に `recordNo` を使った。当時は `domain/MarketMemory.kt` で印字本文と日付を組み立てた。
- `data/model/Memory.kt` の `MemoryPhoto` に任意の `localFile: File?` を追加。既存のリソース名は詳細で引き続き動的参照する。`ui/components/LocalPhoto.kt`、`PhotoGallery.kt` は Coil で端末内写真とフォールバックを表示する。`ui/market/MarketPostCard.kt` は新規投稿の先頭写真を正方形に切り抜いて表示し、既存のサンプルは従来どおりのイラストで表示する。
- `data/photo/PhotoStore.kt`、`ImageProcessor.kt` は撮影先を `cacheDir/market_capture/`、加工用の一時コピーを `cacheDir/market_imports/`、加工済みを `filesDir/market_photos/<セッションID>/<UUID>.jpg` に置く。I/O スレッドで EXIF の回転・反転を反映し、長辺最大1600px、JPEG 品質85で再エンコードする。加工後のファイルに元の EXIF は引き継がない。一時コピーは加工後に削除し、以前のプロセスの加工済みファイルは次回起動時に整理する。
- `AndroidManifest.xml` と `res/xml/file_paths.xml` に `${applicationId}.fileprovider` と `IMAGE_CAPTURE` の `<queries>` を追加。`backup_rules.xml`、`data_extraction_rules.xml` は端末内写真をバックアップ・端末移行から除外する。
- `gradle/libs.versions.toml`、`app/build.gradle.kts` に Coil Compose 3.3.0、androidx.exifinterface 1.4.2 を追加し、`AGENTS.md` 第12章に今回の依存例外を記載した。
- `PostDraftFlowTest.kt` はトリム・図案と必須の切り替え・採番・検索・関連投稿・記録済み対話・削除時のデータおよびファイルの連動を確認する。

## M5 マイページ・お知らせ

5つの下タブがそろった。マイページでは、自分の出品者ページ、出品した記憶、いいねした記憶、アカウント、展示体験、このアプリについてを開ける。お知らせは「あなたへ」「公式」の選択と、それぞれのスクロール位置を保存する。

### ファイル

| ファイル | 内容 |
|---|---|
| `data/MarketSettings.kt` | ログイン必須とデモ投稿の設定 |
| `data/auth/CurrentUserProvider.kt` | 認証状態から現在の自分を解決 |
| `data/AppGraph.kt` | 認証の表示名を投稿ストアへ反映。お知らせを共有し、展示用の記憶リポジトリは必要になった時点で初期化 |
| `data/repository/PostRepository.kt` | `PostFeed` に内部の自分情報を保持。既存の `PostRepository` のメソッドはそのまま利用可能 |
| `data/repository/InMemoryPostRepository.kt` | デモ投稿の初期化、固定IDでの所有権判定、表示名の一括更新 |
| `data/repository/InMemoryCommentRepository.kt` | 追加時に同じストアから最新の投稿者を取得 |
| `data/sample/SamplePosts.kt` | 自分のデモ投稿A・Bと記録 |
| `data/sample/SampleComments.kt` | デモ投稿のコメント4件 |
| `data/sample/SampleNotifications.kt` | 個人通知11件と公式5件。コメントの通知に同じ投稿者・本文・時刻を使用 |
| `data/model/AppNotification.kt` | 通知の種類、送信者、題名の控え、時刻、既読状態 |
| `data/repository/NotificationRepository.kt` | インメモリの通知ストアと読み取り・既読化API |
| `domain/NotificationFormatter.kt` | 通知文と詳細の日付の整形 |
| `ui/market/MarketProfileScreen.kt` | プロフィール、入口タイル、案内画面 |
| `ui/market/MarketCollectionScreen.kt` | 出品・いいね一覧と空の表示 |
| `ui/market/MarketNoticesScreen.kt` | 個人・公式のタブ、通知の行、公式詳細 |
| `ui/market/MainScaffold.kt` | 下タブの未読バッジ |
| `ui/market/MarketHomeScreen.kt` | ホームの下タブへ未読件数を渡す |
| `ui/market/MarketSellerScreen.kt` | 一覧の2列グリッドと空の表示を共用 |
| `ui/market/MarketCommentsScreen.kt` | 下書きの値を画面の呼び出し元から受け取る |
| `ui/navigation/MarketNavigation.kt` | お知らせ・マイページのタブと遷移 |
| `ui/navigation/MarketProfileNavigation.kt` | 一覧2画面、公式詳細、このアプリについて |
| `ui/navigation/MarketDetailNavigation.kt` | コメント送信前の認証判定、ルートのViewModelで下書きを保持 |
| `ui/navigation/MemoryMartNavHost.kt` | 認証確認ダイアログ、既存認証との接続、展示用の記憶の購読 |
| `ui/navigation/Routes.kt` | M5の全画面ルート4件 |
| `res/values/strings.xml` | M5の固定文言と書式 |
| `MarketProfileNoticesTest.kt` | 初期データ、既読範囲、投稿削除後の通知、表示名と所有権を検証 |
| `AGENTS.md` | 第12章に既存の認証を使う例外と展示への導線を記載 |

### 認証・状態

- `CurrentUserProvider.observeMe(): Flow<Seller>` は、クラウドが有効で `AuthRepository.currentUser` に名前があれば現在の表示名を流す。それ以外は「あなた」。IDは `me` のままで、投稿とコメントの表示名は同じストア内で更新する。ログインやログアウトでローカルの投稿の所有権は変わらない。
- `REQUIRE_LOGIN_FOR_POSTING` の既定値は `false`。`true` かつクラウド有効・未ログインの場合に、出品画面を開く前とコメント送信前に確認を出す。既存の `auth` は成功時に直前画面へ戻り、コメントの入力は画面のViewModel内に残る。アカウント画面のログアウトも直前画面に戻る。`SessionViewModel` は従来どおり展示体験のセッションを管理する。
- `SEED_MY_SAMPLE_POSTS` の既定値は `true`。`false` にすると、デモ投稿、付属コメント、対応する個人通知の初期データがなくなり、公式のお知らせは残る。
- マーケットの投稿・コメント・いいね・お知らせはプロセス内だけで管理する。既存の `FirebaseAuthRepository` は認証時に `FirestoreUserDirectory` でユーザー情報を記録する。展示体験の `UserMemoryRepository` は従来の展示画面から利用する。

### 通知リポジトリ

- `observeForMe()` と `observeOfficial()` は新着順の一覧を流す。`observeUnreadCount()` は両方の未読合計を流す。
- `markRead(id)` は1件を既読にし、`markAllRead(scope)` は選択した範囲だけを既読にする。`getOfficial(id)` は公式詳細を取得する。
- デモ投稿を削除しても、通知は投稿時の題名とともに残る。開こうとすると既読になり、削除済みの案内が出る。

## R1 カード用サムネイル

- `data/model/MarketPost.kt` に既定値が `null` の `coverImageName` を追加した。`data/sample/SamplePosts.kt` が公式20件、他の人の16件、自分のデモ2件に拡張子なしの名前を割り当てる。SOLD OUT と新規出品の値は `null`。
- `ui/market/MarketPostCard.kt` は `getIdentifier(name, "drawable", packageName)` で画像を探し、見つからない場合の結果も `remember` で保持する。表示順は、見つかったサムネイル、先頭の端末内写真、既存のイラスト。Coil の `AsyncImage` はカードの制約から読み込みサイズを決め、正方形に切り抜く。サムネイルの読み込み中は既存の薄いアクセント背景を表示し、失敗時はイラストを表示する。
- `res/values/strings.xml` に画像の読み上げ文言、`res/raw/keep.xml` にリソース縮小時の `@drawable/thumb_*` 保持指定を追加した。
- `docs/sample_images.md` に素材の仕様と投稿別の対応表を追記した。`scripts/check_thumbnails.ps1` を追加し、配置した JPEG の有無と同名の重複を読み取り専用で確認できるようにした。



## R2 マイページ・認証・このアプリについて

- マイページの設定リストは「アカウント」と「このアプリについて」の2行。未ログインなら `auth`、ログイン中なら `account` を開く。入店画面の同じ導線も新しい画面を開く。
- `auth` はログイン／新規登録の2タブ。入力内容はタブごとに画面のViewModel内で保持する。検証に `AuthInput`、認証とエラー対応に既存の `AuthRepository` を使う。送信中は進捗を表示し、再送を抑止する。成功時は呼び出し元（マイページ、入店画面、ログイン必須ダイアログを開いた画面）に戻る。クラウド無効時は専用の案内と戻るボタンを表示する。
- `account` はプロフィール、表示名、メールアドレス、ログイン方法、ログアウト確認、端末内データの補足を表示する。マイページから開いた場合はログアウト後にマイページに戻り、「ログアウトしました。」と「ゲストとして利用中」を表示する。入店画面から開いた場合は入店画面に戻る。
- `profile/about` は動的に参照するロゴ、作品名、副題、バージョンのヒーローと、ABOUT・SHELVES・HOW TO・PROJECT・DATA・MOCKUP の6セクションを縦スクロールで表示する。棚名・棚札は既存文字列を再利用する。
- `auth`、`account`、`profile/about` は既存の経路に新しい画面を接続した。`memory/{id}`、`dialogue/{id}`、`soldout/{id}` はマーケット専用になり、`market` クエリと展示用の分岐を廃止した。
- 削除した展示ルートは `shelf`、`receipt`、`write`、`guest-write`、`auth/keep`、`deposit`、`kept/{id}`。コード検索で画面の参照元を確認し、`ui/shelf/ShelfScreen.kt`、`ui/receipt/ReceiptScreen.kt`、`ui/write/WriteMemoryScreen.kt`、`ui/write/KeepMemoryScreen.kt`、`ui/write/KeepMemoryViewModel.kt` を削除した。カテゴリの文字列参照は `ui/shelf/ShelfCategoryResources.kt` に移した。
- `AGENTS.md` 第12章に、展示フローの廃止、マーケット版認証、M4 などで使う部品の継続利用を反映した。入店画面と `SessionViewModel`／`EXHIBITION_MODE` の無操作時の動作は従来どおり。

### 現在の画面・ルート一覧

| ルート | 画面 |
|---|---|
| `entrance` | 入店 |
| `market` | マーケットのグラフ |
| `market/home` | ホーム |
| `market/search` | さがす |
| `post/new` | 出品。下タブ中央から全画面で開く |
| `market/notices` | お知らせ |
| `market/profile` | マイページ |
| `profile/posts` | 出品した記憶 |
| `profile/likes` | いいねした記憶 |
| `notice/{noticeId}` | 公式のお知らせの詳細 |
| `profile/about` | このアプリについて |
| `post/{postId}/complete` | 出品完了・出品受付票 |
| `memory/{id}` | マーケットの記憶詳細 |
| `dialogue/{id}` | マーケットの記録済み対話 |
| `soldout/{id}` | マーケットのSOLD OUT |
| `post/{postId}/comments?focusInput={focusInput}` | コメント。通知からは入力フォーカスなし |
| `seller/{sellerId}` | 出品者のページ |
| `auth?startSignUp={startSignUp}` | ログイン／新規登録、またはクラウド無効時の案内。引数を省略するとログインから開始 |
| `account` | ログイン中のアカウント |

## R3 入店・ホームのヘッダー・下タブ

- 入店画面は白地に、動的参照のロゴ（108dp）、小さな英字ラベル、作品名、2126年の紹介、¥0 の補足、4つの棚の小さな Canvas 図案を並べる。ロゴが無い場合は詰めて表示し、高さが小さい場合は棚の図案を省く。画面に収まらないときは1つの縦スクロールで表示する。下部の「入店する」は高さ52dpを基準にし、未ログイン時だけ既存の `auth` を開くリンクを表示する。ログイン中は `CurrentUserProvider` の表示名で挨拶し、名前が空なら名前なしの挨拶を表示する。
- 入店画面の表示演出は80msずつずらしたフェードと12dpのスライドで、全体800ms。入店ボタンは表示直後から操作できる。アニメーション無効時は最終状態を表示する。
- ホームのヘッダーは上余白8dp、検索欄44dp、間隔4dp、カテゴリ行48dp。チップは高さ32dpを基準に文字13sp、左右12dp、チップ間8dp。フィードと左右12dpで揃え、フィードの上に8dpを取る。ヘッダーの収納量は引き続き実測高さで決める。
- 下タブ本体は56dpで、システムナビゲーションのインセットを下に加える。中央は直径56dpの丸を16dp張り出させ、白い縁4dpを区切り線の上に重ねる。ルートの `MainScaffold` 内で本文と別のレイヤーに置くため、張り出した部分もタップできる。4タブのスクロール領域の末尾は24dpを確保する。
- 旧実装では `MarketHomeRoute` と `marketGraph` の各タブが独自の `MainScaffold` を持ち、画面遷移中に新旧の下タブが重なっていた。「さがす」だけが個別フェードを定義し、「お知らせ」「マイページ」はルートのスライド付き遷移を継承していた。下タブを `NavHost` 外の1か所に移し、本文だけを4タブ共通の150msフェードにした。ナビゲーションの目的地通知で選択と表示を更新し、通知が届くまで直前の状態を使う。未読バッジは24dpのアイコンに重ね、タブの寸法に含めない。
- お知らせ一覧とマイページの本体は、変更前も親から渡されたインセットを使う `Column` だった。認証とお知らせ本文の購読は各画面に置き、下タブは未読数だけを受け取る。
- 変更ファイルは `EntranceScreen.kt`、`EntranceLogoStyle.kt`、`AppGraph.kt`、`strings.xml`、`MainScaffold.kt`、`MarketStyle.kt`、`MemoryMartNavHost.kt`、`MarketNavigation.kt`、`MarketHomeScreen.kt`、`MarketNoticesScreen.kt`、`MarketProfileScreen.kt`、`SearchScreen.kt`、`SearchBrowse.kt`、`docs/MOCK_STATE.md`。

## R4 SOLD OUT 詳細と全画面の点検

- `soldout/{id}` は既存のカード遷移と詳細画面の250〜300msの遷移を継承する。正方形の画像エリアにはフィードと共通の点線イラストとリボンを置き、題名、¥0、SOLD OUT ラベル、いいね数と相対時刻、既存本文、出品者、関連投稿の順に表示する。同じ出品者の別投稿を新着順に最大6件表示し、0件なら一覧全体を省く。
- 固定バーのいいねは記憶詳細と同じ操作部品で、フィードと共通の `PostRepository.feed` と `toggleLike` に接続する。右側に無効な SOLD OUT ボタンを表示する。通常・いいね済み・関連投稿なしのプレビューを追加した。
- 旧画面のレイアウト、再生プレースホルダーの呼び出し、画面下の戻るボタン、旧ステータス2件の文言を削除した。旧画面の呼び出し元は `soldout/{id}` のみ。再生プレースホルダー本体は通常の記憶詳細が使う。
- ルート一覧と `NavHost` の登録を照合した。入店画面と下タブの4画面を除く13画面をコード上で点検した。投稿などが見つからない場合の共通表示にも、上部の戻る矢印を追加した。作り直しが必要な規模の画面はなかった。出品受付票は紙面と既存の閉じる導線を維持し、上の矢印も既存のホームに戻る処理を使う。

| 画面 | ルート | A 上部バー | B 旧装飾 | C 余白・色・角丸 | D 下タブ | E 戻る | 対応 |
|---|---|---|---|---|---|---|---|
| 記憶詳細 | `memory/{id}` | 題名を追加 | 手紙・表示ラベルの旧フォントを整理 | M3 基準 | 非表示 | 呼び出し元 | 修正した |
| AI 対話 | `dialogue/{id}` | 題名と矢印 | 共通バーへ交換 | 既存テーマと20dp余白 | 非表示 | 記憶詳細 | 修正した |
| SOLD OUT | `soldout/{id}` | 中央の題名と矢印 | マーケット版に置換 | 詳細と共通の余白・固定バー | 非表示 | 呼び出し元 | 修正した |
| コメント | `post/{postId}/comments?focusInput={focusInput}` | 共通バー | なし | M3 基準 | 非表示 | 呼び出し元 | 問題なし |
| 出品者のページ | `seller/{sellerId}` | 共通バー | なし | M3 グリッドの余白 | 非表示 | 呼び出し元 | 問題なし |
| 出品 | `post/new` | 共通の戻る矢印 | 共通バーへ交換 | 16dp余白・既存フォーム | 非表示 | 同じ破棄確認・呼び出し元 | 修正した |
| 出品完了（出品受付票） | `post/{postId}/complete` | 共通バー、中央「出品完了」、左に× | マーケットの薄いグレーの面 | 印字・受付印・固定の操作エリア（R5） | 非表示 | 演出中はスキップ、終了後はホームの先頭 | R5 で再開発 |
| 出品した記憶 | `profile/posts` | 共通バー | なし | M3 グリッドの余白 | 非表示 | マイページ | 問題なし |
| いいねした記憶 | `profile/likes` | 共通バー | なし | M3 グリッドの余白 | 非表示 | マイページ | 問題なし |
| お知らせの詳細 | `notice/{noticeId}` | 共通バー | なし | 一覧と共通の12dp余白 | 非表示 | お知らせ | 問題なし |
| アカウント | `account` | 共通バー | なし | 16dp余白・既存テーマ | 非表示 | 退場済みの画面からの二重ポップを防止 | 修正した |
| ログイン／新規登録 | `auth` | 共通バー | なし | 16dp余白・既存フォーム | 非表示 | 呼び出し元。送信中は両方無効 | 問題なし |
| このアプリについて | `profile/about` | 共通バー | R2 の作品紹介ロゴ | 16dp余白・既存テーマ | 非表示 | マイページ | 問題なし |


## R5・R6 出品完了・出品受付票（旧称：預かり証）

- `post/{postId}/complete` は、共通の上部バー（中央「出品完了」、左に×）、キャプション、細い受付口、白い伝票、ひとこと、固定の操作エリアで構成する。本文のスクロールは1つ。印字が進むと紙の下端を追い、小さな画面では受付印が見える位置で止め、演出後に手動で下まで読める。
- `ListingReceiptFormatter`（R8 で改名）は投稿の `recordNo`、投稿時刻（端末の現地時刻、年は2126）、題名、棚、現在の出品者の表示名、写真、¥0を組み立てる。当時は、お届け物のお届け先・手渡しの状態や配達予定日（受付の100年後）も印字した。紙には44dpの図案、点線、ミシン目とお礼を置く。
- `PrintAnimationSpec` の時刻は、画面を開いてからの経過時間（ms）。`APPEAR_END_MS=250`、`FEED_END_MS=2250`、`STAMP_START_MS=2450`、`STAMP_CONTACT_MS=2610`、`CAPTION_START_MS=2850`、`ACTIONS_START_MS=3150`、`TOTAL_MS=3650`。紙は受付口の下でクリップし、序盤と終盤はゆっくり、中盤は速く、`FEED_STEPS=72` の段階で送り出す。R6 で印字中の横振れ、着地と押印時の沈み込み、紙の傾きを削除した。紙は全区間でまっすぐ。2250〜2450ms は紙が止まる静かな間で、インジケーターは点滅（`LED_PERIOD_MS=900`）からシアンの点灯に切り替わる。
- 受付印は見出しの右に置き、72dpの二重円を−12°傾ける。二重円、「受付済」、日付は既存の `LikeRed` を使う。`STAMP_PRESS_MS=160` で1.8倍から等倍、`STAMP_INK_MS=80` で不透明度0.9、`STAMP_RECOVERY_MS=120` で0.96倍から等倍に戻る。接触時には Confirm（Android 10以前はTextHandleMove）の触覚を1回出す。操作欄は12dp下から現れる。
- タップまたはシステムの戻るで `SKIP_MS=150` の補間を使い、最終状態にする。左上の×はホームに戻る。再生開始は `rememberSaveable` に記録し、バックグラウンドに移ると最終状態にする。端末のアニメーション無効設定、再生成時の復元、スキップでは触覚を省く。プロセス終了で投稿自体が消えた場合は、モックの保存方針に沿って既存の欠損画面を表示する。
- 確定時はホームまでポップしてから完了画面を積む。「記憶を見る」と「続けて出品する」は、ホームの上に新しい詳細または空のフォームだけを積む。「ホームに戻る」、×、終了後のシステムの戻るでは、ホームの先頭とヘッダーを復元する。
- 旧表示専用の `PaperSlip.kt`、`SlipPrinter.kt`、`PrinterOutlet.kt`、旧 `AcceptanceStamp.kt` を参照確認のうえ削除した。旧画面のボタン分岐、旧プレビュー、旧伝票の採番とレイアウト用の行プランは、新しい画面とマーケットの伝票データに置き換えた。アニメーション無効設定の判定は再利用する。

## R7 サムネイルとほかの写真

- 詳細への遷移時に `MarketPost` を `Memory` に変換していたため、詳細には `coverImageName` が渡らなかった。最上部は固定の `PackageIllustration` で、既存の写真ページャーは本文中の `Memory.photos` だけを表示していた。
- サンプルのサムネイルは `MarketPost.coverImageName`、新規出品は `MarketPost.thumbnail: MemoryPhoto?` に持つ。ほかの写真は従来の `Memory.photos` に追加順で最大3枚。既存の `addPost(post, record)` に加え、既定値つきの `thumbnail` 引数を持つオーバーロードを追加した。投稿と記録は `InMemoryPostRepository` 内にあり、永続データの移行は不要。加工済み JPEG は端末内に置き、前セッションのファイルを起動時に整理する。
- `MarketPostImages` がリソース名を動的に解決し、利用できるサムネイルをリソース、端末内写真の順に選ぶ。一覧カードはサムネイルか図案を表示する。詳細は、先頭にサムネイル、続けて利用できるほかの写真を表示し、全候補が欠損または読み込みに失敗したときは図案を表示する。既存の4:3のページャーとインジケーターを再利用する。M4 と R1 の画像表示順はこの仕様で上書きする。
- `PostPhotos` は160dpの `ThumbnailField` と最大96dpの `OtherPhotoTiles` を表示する。棚と図案の選択は空のサムネイル枠に反映する。撮影とライブラリ選択は共通の `PhotoSourceSheet` から起動し、取り込み先の `PostPhotoTarget` を `SavedStateHandle` に保持する。取り込みは両方とも既存の `PhotoStore` と `ImageProcessor` を使う。
- 個別削除、差し替え、フォーム破棄で、フォームが所有する不要な JPEG と一時撮影ファイルを整理する。出品後は投稿が両方の写真を所有する。出品の削除ではコメント・いいね・記録を取り除き、ほかの投稿から参照されていない加工済み JPEG を削除する。
- 出品受付票の写真枚数には、出品時に追加したサムネイルとほかの写真の両方を含める。

## R8 出品受付票の切り離しと紙面

- 受付口は紙と同じスクロール領域にあり、印字中はその直下の描画領域で紙を矩形クリップする。`PrintAnimationSpec.CUT_START_MS=3150` から `CUT_DURATION_MS=400` の間に受付口を縮めてフェードアウトし、紙の上端に下端と同じ6dpのミシン目を出す。紙の内容位置は固定し、切り離しの間は自動スクロールを止める。全体は3650ms。スキップ、アニメ無効、再生成でも受付口のない状態に着地する。キャプションと紙の間は最終状態で16dp。
- R8 時点では、紙の上端から24dp以上離して、中央に「MEMORY MART」「記憶を売る店」「2126年 本店」を配置した。4dp間隔の二重の点線に続けて「出品受付票」を表示した。項目は従来の順序で左にラベル、右に値を配置した。
- `ReceiptCodePayload.kt` が `memorymart://receipt?v=1&no=<伝票番号>` の作成と解析を行う。`ReceiptCodeEncoder.kt` が行列を生成し、`ListingReceiptQr.kt` が注記とお礼の間に120dp角のQRを描く。静止領域は4モジュールで、各モジュールは整数ピクセル。生成失敗時も中央の伝票番号は表示する。
- Version Catalog に `com.google.zxing:core:3.5.3` を追加した。使用箇所は生成の実装のみ。誤り訂正 M、UTF-8、ライブラリ側の余白0で等倍の行列を受け取る。
- バーコードに関する削除は `SlipBarcode.kt`、`SlipBarcodePattern.kt`、`SlipBarcodePatternTest.kt` と描画の呼び出し。紙面のお礼の直前にあった願いの文と、対応する `listing_receipt_message` も削除した。
- バーコード版で実施済みの改名は `ui/deposit/` → `ui/listingreceipt/`、`DepositReceiptScreen.kt` → `ListingReceiptScreen.kt`、`DepositReceiptPreviews.kt` → `ListingReceiptPreviews.kt`、`DepositPaper.kt` → `ListingReceiptPaper.kt`、`DepositSlipFormatter.kt`／`DepositSlipFormatterTest.kt` → `ListingReceiptFormatter.kt`／`ListingReceiptFormatterTest.kt`。関連する画面・モデル・関数は `ListingReceipt` 系、リソースキーは `listing_receipt_` 系。QR版で追加の改名はない。

| 修正前 | 修正後 |
|---|---|
| 預かり証 | 出品受付票 |
| 記憶を、お預かりしています… | 出品を、受け付けています… |
| お預かりしました。 | 出品を、受け付けました。 |
| お預かりした記憶 | 出品した記憶 |
| お預かり内容 | 記憶の内容 |
| お届け先、手渡し（すでに渡した／まだ渡していない）、配達予定日（予定） | 削除 |
| ※ 配達状況の確認は、100年後にお願いします。 | NOTE<br>出品した記憶は、マイページの「出品した記憶」から見られます。<br>出品の削除は、記憶の詳細ページから行えます。 |
| お礼の直前にあった願いの文（`listing_receipt_message`） | 削除 |

### 将来の拡張メモ（QR）

展示では、来場者が出品受付票のQRコードを読み込む演出を想定する。`ReceiptCodePayload` で版を判定して伝票番号を取り出せる。内容には個人情報や記憶の本文を含めない。読み取り機能、URLスキーム登録、通信は現時点で未実装。

## R9 出品受付票の店名と受付印

- 紙の中央上部に「MemoryMart」「記憶を売る店」を置き、8dp空けて「HAL東京店」「東京都新宿区西新宿1-7-3」を続ける。住所は11spで、幅が足りないときは中央揃えで2行に折り返す。点線は1本、上下各12dpの余白にし、「出品受付票」から項目行までは `ReceiptTitleGap`（14dp）空ける。
- 旧店名、英字タイトルとその文字列リソース、44dpの棚の図案と押印欄を削除した。棚の名称は項目行に残る。受付店の値にも紙専用の店名を使う。
- 項目行を基準に押印する R9 の配置は、R10 で住所と点線を基準にした紙の上部右側に変更した。本文に余白を作らないオーバーレイと、対応端末の `BlendMode.Multiply`、透明度0.9は継続する。
- R9 で加えた押印位置から求めるスクロール上限は、R10 で従来の追従スクロールとともに廃止した。

## R10 印字と受付印・入店画面

- 以下の入店ロゴのサイズは R13 で上書きした。文字サイズは R12 の記録を参照。

- R9 までの `ListingReceiptPrinter` は、固定クリップの内側で紙を `graphicsLayer.translationY` によって72段階で送る一方、単一の `LaunchedEffect` 内の `snapshotFlow` と `scrollBy` で段階化前の連続量を追っていた。追従が始まると、段の間で紙が止まってもスクロールが進んで表示上の紙が上へ戻り、次の段で下へ進む。R6 では紙そのものの横振れなどを削除した。R8 の受付口の再計測は3150ms以降で、印字の時間帯より後に始まる。R9 の上限は受付印と紙の相対座標から求めていた。上限で停止するまで、連続量と段階量が表示位置に混在した。作業フォルダに Git 履歴がなく、変更の初出は現行コードと本記録を照合した範囲に限る。
- R10 は先頭に固定し、演出終了またはスキップの着地後から手動でスクロールできる。 `PaperPrint` の1本の `Animatable` を通常再生と150msのスキップで使う。描画時に `calculatePrintFrame` が正規化した送り量を既存の72段階に分け、紙の送り量を整数ピクセルに丸める。受付口の上下端も丸め、両端の差を受付口の高さ、下端をクリップの上端に使う。紙とスクロール領域は最終寸法で計測し、切り離し中も受付口と紙は描画で動かす。
- `ListingReceiptHeading` は `TextLayoutResult.getLineRight` で住所の最終行の右端を取得し、点線を含む部品の実測高さから点線の位置を求める。円の左端は住所右端の6dp内側、円の中心は点線の4dp上。紙の右端から8dpを確保するよう横位置を制限する。項目行とは別に配置し、押印の動きは従来の仕様に従う。
- 入店画面は白地で、画面の約45%の高さを中心に任意の88dpロゴ、1行の `MemoryMart`（最大40sp）、16spの副題、120dpの点線、等幅の `WELCOME` を配置した。入店ボタンは共通の `MartButton` を使い、有効表示幅から左右24dpずつ引いた幅と320dpの小さい方、高さ52dp、下の安全領域から48dp上に置く。未ログイン時は下に既存のログインリンクを置き、ログイン中は上に既存の挨拶を表示する。各要素は80msずつ遅れ、300msで8dp下から現れる。全体は780ms。システムのスプラッシュとウィンドウ背景にも既存の白を使う。

| 箇所 | 修正前 | 修正後 |
|---|---|---|
| 入店のブランド名、上部バー、アプリ紹介のブランド名 | MEMORY MART | MemoryMart |
| 入店ロゴの読み上げ | MEMORY MART のロゴ | MemoryMart のロゴ |
| アプリ紹介の見出し | MEMORY MARTとは | MemoryMartとは |
| アプリ紹介の作品説明 | MEMORY MART は、人の記憶を保存して… | MemoryMart は、人の記憶を保存して… |
| 公式のお知らせ | MEMORY MARTへ、ようこそ | MemoryMartへ、ようこそ |
| ランチャー名、受付票の店名・受付店 | MemoryMart | 共通の `brand_name` を参照して MemoryMart と表示 |
| 入店の副題 | 記憶を売る店（30sp） | 記憶を売る店（16sp） |
| 入店の紹介と補足 | 2126年。100年前の記憶が並ぶ、小さなお店。／すべての記憶は、¥0。 | 入店画面の点線と WELCOME に置き換え |
| 入店の操作と挨拶 | 入店する／ログイン／新規登録／ログイン中の挨拶 | 同じ文言を共通のボタンと既存の挨拶で表示 |

- `SampleMemories.kt` と `SamplePosts.kt` の記憶本文にアプリ名の該当表記はない。上部の押印、短い題名・20字の題名、紙幅264dp、フォント1.3倍、入店画面の幅320dp、ロゴあり・なしをプレビューで確認できる。

## R11 入店画面の認証入口とアプリ紹介

- 以下の両画面のロゴサイズとロゴ下の余白は R13 で上書きした。文字サイズは R12 の記録を参照。

- 入店ロゴの幅を88dpから128dpに変更した。高さ600dp未満は幅104dp。残りの高さに合わせて点線と `WELCOME` を省き、ロゴを104dp、80dpの順に縮める。ロゴ下は24dp。素材は1511×1041pxで、任意のロゴが無い場合はその余白も省く。
- 下部の「入店する」と副ボタンは同時に登場する。未ログイン時はクラウドの設定に関わらず「ログイン」「新規登録」を表示し、ログイン中は挨拶と「アカウント」を表示する。下の安全領域から48dp、高さ600dp未満は24dp空ける。「入店する」はゲストでもホームへ進む。
- `auth` に省略可能な Boolean クエリ `startSignUp` を追加した。既定値は `false` でログイン、`true` で新規登録から始める。開始タブは復元されたナビゲーション引数から取得し、認証成功後は呼び出し元に戻る。入店画面は既存の認証状態の購読で表示を更新する。
- 「このアプリについて」のロゴは最大150×88dpの枠（配置済み素材の描画は約128×88dp）から最大160×110dpの描画領域に変更した。幅は画面の40%以下。`MemoryMart` は11spから最大28sp、「記憶を売る店」は24spから13spに変更した。ヒーローの14spの紹介文は `market_about_tagline` とともに削除した。バージョン表示と6セクションを維持する。

## R12 ブランド表示の共通化

- 以下の両画面のロゴサイズとロゴ下の余白は R13 で上書きした。

| 画面・要素 | 修正前 | 修正後 |
|---|---|---|
| 入店ロゴの幅 | 128dp。高さ600dp未満は104dp。最小80dp | 160dp。高さ600dp未満は128dp。最小96dp |
| 紹介ロゴの枠 | 幅160dp・高さ110dpが上限。画面幅の40%以内 | 幅159dpが上限。画面幅の40%以内。素材の縦横比を保持 |
| 入店の `MemoryMart` と副題 | 最大40sp・16sp | 最大40sp・16sp |
| 紹介の `MemoryMart` と副題 | 最大28sp・13sp | 最大36sp・16sp |

- 紹介ロゴの旧上限160dpの約1.2倍は192dpで、入店の通常幅160dpより小さくする条件と両立しない。大小関係を優先して159dpを上限にした。幅320dpでは両版の紹介ロゴが128dp、幅360dpでは144dpになる。素材の `logo_memory_mart.png` は1511×1041px。
- 紹介のタイトルは `labelSmall` を基に、通常の太さ、2spの字間、`onSurfaceVariant`（不透明な #6B7280）を指定していた。薄さの原因は色の指定。入店を基準に `headlineMedium`、標準書体、太字、−0.5sp、`onSurface`（不透明な #111827）、行高の自動設定、1行・中央揃えを共通にした。紹介の副題は `headlineSmall`、太字、既定の字間0spと未指定の行高、継承した `onBackground`（#111827）から、入店と同じ `bodyMedium`、標準書体・通常の太さ、字間0.2sp・行高22sp、`onSurfaceVariant`、16sp・中央揃えに変更した。
- `ui/components/BrandBlock.kt` の `BrandBlock` は `logo`、`logoWidth`、`titleSize`、`logoGap`、`titleGap`、各要素の任意の `Modifier` を受け取る。ロゴは `rememberBrandLogo` で動的に探し、無ければ画像とその下の余白を省く。ロゴ下とタイトル下の余白は入店24dp・0dp、紹介16dp・4dp。入店の登場演出は呼び出し側の修飾子から適用する。
- 入店は操作欄の実測高を先に確保し、点線と `WELCOME` の省略、ロゴの縮小、ヒーローのスクロールの順に残りの高さに収める。操作欄だけでも有効高さを超える場合は、操作欄をスクロールしてすべてのボタンに届くようにする。両画面にロゴあり・なし、幅320dp・フォント1.3倍を確認できるプレビューを用意した。

## R13 入店・アプリ紹介のロゴ拡大

| 画面 | ロゴ幅（修正前 → 修正後） | ロゴ下の余白（修正前 → 修正後） |
|---|---|---|
| 入店 | 160dp → 192dp、高さ600dp未満は128dp → 152dp、最小96dp → 112dp | 24dp → 24dp |
| このアプリについて | 最大159dp → 191dp、画面幅の40%以内 → 50%以内（画面幅320dpでは128dp → 160dp） | 16dp → 0dp |

- 入店はボタン群の実測高を先に確保する。残りの高さに収まらなければ点線と `WELCOME` を省き、ロゴを152dp、112dpの順に縮める。ロゴは左右それぞれ16dp以上を確保できる幅に収める。最大高さは192dp。
- 紹介の上限191dpは旧上限159dpの約1.2倍で、通常の入店ロゴ幅192dpを下回る。
- `drawable-nodpi/logo_memory_mart.png` は1511×1041px。完全に透明な外周は左184px、上204px、右166px、下278px。紹介では画像枠の下の余白を0dpとしても、幅160dpでロゴの図柄の下に約29dpの透明域が残る。両画面のロゴ下の余白は引き続き `BrandBlock` の `logoGap` で指定する。
- 入店の通常・幅320dp・高さ560dp・フォント1.3倍と、紹介ヒーローの通常・幅320dp・フォント1.3倍を個別のプレビューで確認できる。


# MemoryApi の組み込み

`data/api/MemoryApi.kt`（Azure のバックエンド。制作者が追加したファイルで、内容は変更しない）の関数を、すべてアプリから使う。AGENTS.md 第12章の「ネットワーク・新規依存を追加しない」に対して、制作者の指示で例外とする。依存に OkHttp 4.12.0 を追加（Android Studio で Sync が必要）。

| 画面・ボタン | MemoryApi |
|---|---|
| ホームの一覧、引っ張って更新、起動時、ログイン・ログアウト時 | `listMemories`、`listCategories`、`getDownloadLinks`（写真・音声を `cacheDir/api_media/` に保存） |
| 出品する（写真と音声があるとき） | `saveMemory`（内部で `createMemory` → `requestUploadUrls` → アップロード → `verifyMemory`） |
| 出品する（それ以外） | `createMemory`（写真だけのアップロードは、MemoryApi の公開関数では行えない） |
| 削除 | `deleteMemory` |
| さがす（キーワードの検索結果） | `searchMemories`（棚を1つ選んでいるときは、その `categoryId` を渡す）。サンプルの記憶は従来どおり端末内で検索する。 |
| 記憶詳細の音声 | `getDownloadLinks` で保存した音声を `MediaPlayer` で再生（デモ表示なし） |

- `data/repository/ApiPostRepository.kt`：`InMemoryPostRepository` を包む `PostRepository`。`AppGraph.posts` はこれを返す。いいね・コメント・お知らせは従来どおりインメモリ。
- `data/api/ApiMemoryMapper.kt`：API の記憶を `MarketPost` に変換。投稿IDは `api-<memoryId>`。カテゴリは名前（飲み物／スナック／缶詰／お届け、または英語）で、合わなければ一覧の順で4つの棚に対応させる。図案は棚の中から memoryId で決める。ほかの人の出品者名は「MemoryMart の利用者」。
- 出品画面に「音声」欄（任意、端末の音声ファイルを選ぶ）を追加。`PostDraft.audio`、`PhotoStore.importAudio()`。
- 公開範囲は `public` で送る。
- ログインしていないときは、`MemoryApi` が匿名ログインしてトークンを得る。`FirebaseAuthRepository` は匿名ユーザーをゲストとして扱う（`currentUser` は null、Firestore のユーザー記録もしない）。
- Logcat のタグ `MemoryApi` に、関数ごとの成否と HTTP ステータスだけを出す（記憶の本文・トークンは出さない）。
