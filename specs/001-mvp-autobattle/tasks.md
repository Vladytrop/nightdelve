# Tasks: MVP — сборка и автобой

**Input**: `specs/001-mvp-autobattle/spec.md`, `plan.md`

Формат: `[ID] [P?] [Story] Описание — путь`. [P] — можно параллельно.

## Phase 1: Основа (блокирует всё остальное)

- [x] T001 Конституция проекта — `.specify/memory/constitution.md`
- [x] T002 Multi-module `core` + `sim` на Java 25, `release 21` для `core` — `settings.gradle.kts`
- [x] T003 Каркас симулятора с seeded RNG — `sim/src/main/java/com/game/nightdelve/sim/SimMain.java`

## Phase 2: Модель боя (пакет `core/combat`)

- [x] T004 [P] `Element` с множителями 130/100/65 — `core/.../element/Element.java`
- [x] T005 [P] `Rng` (SplitMix64, неизменяемый) — `core/.../combat/Rng.java`
- [x] T006 `Effect` (sealed: Damage/Heal/Status) и `Technique` — `core/.../content/`
- [x] T007 `Charm`, `HeroProfile`, `EnemyTemplate` — `core/.../content/`
- [x] T008 `Combatant`, `ActiveStatus`, `Loadout` — `core/.../combat/`
- [x] T009 `CombatEvent` (sealed) и `Outcome` — `core/.../combat/`
- [x] T010 `CombatEngine`: накопитель действий, кулдауны, эффекты, лимит ходов —
      `core/.../combat/CombatEngine.java`
- [x] T011 `BattleAnalysis`: урон по техникам, пустые кулдауны, стихийное попадание —
      `core/.../combat/BattleAnalysis.java`

**Ворота**: `CombatEngineTest` — победа, поражение, лимит ходов, тай-брейк,
базовая атака при полном кулдауне.

## Phase 3: Контент MVP (US1)

- [x] T012 JSON: 8 техник, 4 амулета, 3 врага, профиль героя —
      `core/src/main/resources/content/`
- [x] T013 `ContentLibrary` + `ContentLoader` + валидация —
      `core/.../content/ContentLoader.java`
- [x] T014 Тест валидации: неизвестная техника у врага, отрицательная скорость —
      `core/src/test/.../ContentLoaderTest.java`

## Phase 4: UI (US1)

- [x] T015 Модуль `ui` на Compose Desktop — `ui/build.gradle.kts`
- [x] T016 Экран сборки: 4 техники, 2 амулета, пересчёт характеристик — `ui/.../SetupScreen.kt`
- [x] T017 Экран боя: полосы HP, лента событий, ускорение и пропуск — `ui/.../BattleScreen.kt`
- [x] T018 Итог: исход, seed, разбор, повтор — `ui/.../ResultScreen.kt`
- [x] T019 Переходы между экранами, тема, запуск — `ui/.../Main.kt`

## Phase 5: Детерминизм и баланс (US2, US3)

- [x] T020 Property-тест: 1000 случайных сборок, одинаковый seed → одинаковый лог —
      `core/src/test/.../DeterminismPropertyTest.java`
- [x] T021 Симулятор: `--battles N --seed S`, отчёт по проценту побед —
      `sim/.../SimMain.java`
- [x] T022 Прогон 10 000 боёв, зафиксировать числа в `specs/001-mvp-autobattle/balance.md`

## Проверка

- [x] T023 `gradlew build` зелёный, симулятор укладывается в 10 секунд на 10 000 боёв
- [x] T024 Ручной прогон UI: сборка → бой → итог → повтор по seed
