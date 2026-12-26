# GlucoLog — 임신성 당뇨 식단·혈당 기록 시각화 앱

<p align="center">
  <img src="design/ic_launcher_source.png" alt="GlucoLog App Icon" width="120" />
</p>

**GlucoLog**는 **임신성 당뇨(GDM) 관리를 위해 매일 혈당과 식단을 체크하는 사용자**를 위한 Android 전용 시각화 앱입니다.

매번 앱을 열어 식단과 혈당을 일일이 입력하는 번거로움을 줄이기 위해, **피클(Pickle)과 같은 AI 에이전트에 Google Drive를 연동해 대화·사진·메모로 혈당과 식단을 기록**하고, **GlucoLog는 Google Drive에 누적된 기록표(`.xlsx` / Google Sheets)를 읽어 직관적인 그래프와 식단 상세 정보로 시각화**하는 것을 목표로 설계되었습니다.

---

## 핵심 워크플로우

```mermaid
flowchart LR
    U["사용자 (산모)"] -->|"식단·혈당 대화/사진 전달"| A["AI 에이전트 (예: 피클)"]
    A -->|"규격에 맞춰 행 추가"| D["Google Drive\n식단·혈당 기록표 (.xlsx / Sheets)"]
    D -->|"파일 선택 또는 링크 동기화"| G["GlucoLog Android 앱"]
    G -->|"일·주·월·기간 그래프 & 식단 상세 확인"| U
```

> **앱 사용 전 필수 안내**: AI 에이전트가 GlucoLog와 호환되는 형식으로 Google Drive에 데이터를 저장하도록 **[에이전트용 기록 작성 지침서 (`docs/AGENT_GUIDE.md`)](docs/AGENT_GUIDE.md)**를 먼저 에이전트에 등록해 주세요.

---

## Android 앱 다운로드 및 설치

스마트폰 브라우저에서 아래 링크에 접속해 APK를 바로 내려받아 설치할 수 있습니다.

- **최신 릴리즈 페이지**: [GlucoLog Releases (Latest)](https://github.com/byjangkr/GlugoLog/releases/latest)
- **v1.0.1 APK 직접 다운로드**: [GlucoLog-v1.0.1.apk](https://github.com/byjangkr/GlugoLog/releases/download/v1.0.1/GlucoLog-v1.0.1.apk)

### 설치 방법 (Android 8.0 이상)
1. 스마트폰에서 위 **`GlucoLog-v1.0.1.apk`** 링크를 눌러 다운로드합니다.
2. 다운로드된 APK 파일을 실행합니다. ("출처를 알 수 없는 앱 설치" 안내가 나오면 브라우저/파일 앱의 설치 권한을 허용해 주세요.)
3. 앱 실행 후 우측 상단의 **`가상 데이터 (프로토타입)`** 배지를 눌러 본인 Google Drive의 엑셀 기록표(`.xlsx`)를 열거나 공유 링크로 동기화합니다.

---

## 주요 기능

### 1. 임신성 당뇨 맞춤형 혈당 기준선 시각화
- **공복 혈당 기준선 `95 mg/dL`**: 파란색 점선 및 **다이아몬드(◆) 마커**로 표시되며, 보기 기준 모드와 관계없이 공복 기록은 항상 공복 기준점으로 판정합니다.
- **식후 1시간 뒤 기준선 `140 mg/dL`**: 주황색 점선 기준선 및 초과/안정 영역 음영 표시
- **식후 2시간 뒤 기준선 `120 mg/dL`**: 보라색 점선 기준선 표시
- **빠른 기준 전환 및 사용자 맞춤 설정**:
  - 메인 화면 상단에서 `1시간 140` / `2시간 120` / `시점별 자동`을 원탭으로 전환할 수 있습니다.
  - `⚙ 설정` 시트에서 1시간·2시간·공복 기준치를 직접 조정하고 기기에 영구 저장(`SharedPreferences`)할 수 있습니다.

### 2. 4가지 기간 보기 모드
- **일별 (`일별`)**: 00시~24시 시간대별 혈당 추이선과 각 측정 수치 라벨
- **주별 (`주별`)**: 월~일 요일별 혈당 분포(최소~최대 범위, 개별 점, 일평균 추이선)
- **월별 (`월별`)**: 한 달간의 일별 최고·평균 추이 그래프 + **월간 달력 기준 달성 현황 히트맵**
- **기간 (`기간`)**: `시작일`~`종료일` 직접 선택(`DatePickerDialog`) 및 빠른 프리셋(`최근 7일`, `14일`, `30일`, `전체 기간`)

### 3. 수치 클릭 시 식단 상세 정보 & 날짜별 구분 목록
- 그래프 위의 혈당 점이나 하단 기록 카드를 누르면 **식단 상세 시트**가 열려 당시 섭취한 음식 목록, 기준치 대비 초과/안정 상태 게이지 바, 비고 메모를 확인할 수 있습니다.
- `기간` 모드 및 `주별`·`월별`의 `전체 보기`에서는 **날짜별 가로 구분선과 일일 요약 배지**(건수·초과 횟수·최고 혈당)로 묶어 가독성 높게 나열합니다.

### 4. Google Drive 기록표 연동
상단 데이터 상태 배지를 눌러 다음 두 가지 방식 중 편한 방법으로 연동할 수 있습니다.
1. **Google Drive / 기기에서 기록표(`.xlsx`) 열기**: Android 시스템 파일 선택기(`OpenDocument`)에서 Google Drive의 엑셀 파일을 직접 선택해 불러옵니다.
2. **Google Drive 공유 링크 / File ID 동기화**: `drive.google.com/file/d/...` 또는 `docs.google.com/spreadsheets/d/...` 링크(또는 File ID)를 입력해 내려받아 동기화합니다(비공개 파일용 선택적 OAuth 2.0 Bearer Token 지원).

불러온 기록표는 앱 내부 캐시에 저장되어 오프라인·재실행 시에도 바로 표시됩니다.

---

## 프로젝트 구조

```text
GlucoLog/
├── design/
│   └── ic_launcher_source.png          # 앱 아이콘 원본 (1024x1024)
├── docs/
│   └── AGENT_GUIDE.md                  # AI 에이전트(피클 등)용 Google Drive 저장 지침서
└── app/src/
    ├── main/java/com/glucolog/app/
    │   ├── MainActivity.kt             # 메인 화면, 기간 선택, 파일 선택기 연동
    │   ├── model/GlucoseModels.kt      # 혈당·식단·기준치·보기 모드 모델
    │   ├── data/
    │   │   ├── drive/
    │   │   │   ├── ExcelGlucoseWorkbookParser.kt   # 순수 Kotlin .xlsx 파서
    │   │   │   └── GoogleDriveDataSource.kt        # Drive 링크/API 다운로드 및 로컬 캐시
    │   │   ├── mock/MockGlucoseDataProvider.kt     # 미리보기용 가상 데이터
    │   │   └── settings/ThresholdSettingsStore.kt  # 기준치 설정 저장소
    │   └── ui/
    │       ├── GlucoLogViewModel.kt                # 상태 관리 및 기간·기준치 계산
    │       ├── components/GlucoseCharts.kt         # 일/주/월/기간 Canvas 차트
    │       ├── components/MealDetailComponents.kt  # 식단 상세·날짜 구분선·설정·Drive 시트
    │       └── theme/Theme.kt                      # Material 3 컬러·타이포그래피
    └── test/java/com/glucolog/app/
        ├── GlucoseRepositoryTest.kt    # .xlsx / JSON / Drive URL 파싱 테스트
        ├── GlucoLogViewModelTest.kt    # 기준치(95/120/140) 및 기간 필터링 테스트
        └── GlucoLogScreenTest.kt       # Robolectric Compose UI E2E 테스트
```

---

## 기술 스택

- **Language**: Kotlin
- **UI**: Jetpack Compose, Material Design 3, Custom Canvas Charts
- **Architecture**: MVVM (`ViewModel` + `StateFlow`), Repository Pattern
- **Excel Parsing**: Zero-dependency 순수 Kotlin `.xlsx` 파서 (`java.util.zip.ZipInputStream` + DOM XML)
- **Testing**: JUnit 4, Kotlin Coroutines Test, Robolectric + Compose UI Test
- **Android SDK**: `minSdk 26` / `compileSdk 34` / `targetSdk 34`

---

## 빌드 및 테스트

Android Studio에서 프로젝트를 열거나 터미널에서 아래 명령으로 테스트 및 디버그 APK를 빌드할 수 있습니다.

```bash
# 단위 테스트 및 Compose UI 테스트 실행
./gradlew testDebugUnitTest

# 디버그 APK 빌드
./gradlew assembleDebug
```

빌드된 APK는 `app/build/outputs/apk/debug/app-debug.apk`에 생성됩니다.

---

## 면책 안내

이 앱은 개인의 식단 및 혈당 기록을 정리·시각화하기 위한 보조 도구이며, 의학적 진단이나 처방을 대체하지 않습니다. 임신성 당뇨 관리 목표 수치(공복·식후 기준치)는 담당 주치의의 안내에 따라 앱 내 `⚙ 설정`에서 조정해 사용해 주세요.
