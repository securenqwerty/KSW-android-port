# Material 3 Design Guidelines
Интерфейс и анимации строго следуют спецификациям **Material Design 3 (`m3.material.io`)** с поддержкой динамических цветов Material You (Android 12+) и тёмной палитры по умолчанию.

- **Поверхности и форма (Shape Scale)**:
  - `surface` (`#0F1413`) — основной фон, верхняя панель `TopAppBar` (`64 dp`).
  - `surfaceContainerLow` (`#171D1B`) — модальные и стандартные нижние панели (`28 dp` сверху, `0 dp` снизу, без рамки), нижняя панель действий.
  - `surfaceContainerHighest` (`#303635`) — карточки `FilledCard` (`12 dp`, elevation 0).
  - `surfaceContainerHigh` (`#252B2A`) — `SearchBar` (`56 dp`, `28 dp` pill), горизонтальный `Floating Toolbar` (`64 dp`, `32 dp` pill, `8 dp` padding, `4 dp` между кнопками).
- **Компоненты**:
  - **Filter Chips**: высота `32 dp`, `8 dp` в покое → полная таблетка (`16 dp`) при выборе (`secondaryContainer` / `onSecondaryContainer`), промежуток `8 dp`.
  - **Кнопки**: `Filled` (`primary` / `onPrimary`) для главного действия, `Filled Tonal` (`secondaryContainer`) для вторичного, `Outlined` (`1 dp outlineVariant`) для вспомогательных, `Text` для «Отмена» в диалогах.
  - **FAB**: `56 × 56 dp`, скругление `16 dp`, отступы `16 dp`, иконки `24 dp`.
  - **Bottom Sheets**: `28 dp` сверху, ширина до `640 dp`, ручка перетаскивания `32 × 4 dp` (`onSurfaceVariant` 40%), затемнение `32%` (`modal`). Панель «Настроить шейдер» — бесшовный edge-to-edge **Standard Bottom Sheet** с векторным шевроном 22 × 22 dp.
  - **Элементы управления**: `MaterialSwitch`, `Slider` (включая RGB-ползунки), однострочные пункты списков `56 dp`.
- **Анимации (Motion Tokens)**:
  - `Emphasized` — `cubic-bezier(0.2, 0.0, 0.0, 1.0)` (трансформации на экране, поворот шеврона, индикатор чипов — `300 ms`).
  - `Emphasized Decelerate` — `cubic-bezier(0.05, 0.7, 0.1, 1.0)` (вход экранов, раскрытие панелей — `400 ms`).
  - `Emphasized Accelerate` — `cubic-bezier(0.3, 0.0, 0.8, 0.15)` (выход, сворачивание — `200 ms`).
  - `Standard` — `cubic-bezier(0.2, 0.0, 0.0, 1.0)` (нажатия `0.97×`, `100 / 200 ms`, без пружинного перескока).
