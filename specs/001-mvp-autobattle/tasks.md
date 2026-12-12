# Tasks: MVP — сборка и автобой

**Input**: `specs/001-mvp-autobattle/spec.md`, `plan.md`

Формат: `[ID] [P?] [Story] Описание — путь`. [P] — можно параллельно.

## Phase 1: Основа (блокирует всё остальное)

- [x] T001 Конституция проекта — `.specify/memory/constitution.md`
- [x] T002 Multi-module `core` + `sim` на Java 25, `release 21` для `core` — `settings.gradle.kts`
- [x] T003 Каркас симулятора с seeded RNG — `sim/src/main/java/com/game/nightdelve/sim/SimMain.java`

## Phase 2: Модель боя (пакет `core/combat`)

- [ ] T004 [P] `Element` с множителями 130/100/75 — `core/.../element/Element.java`
- [ ] T005 [P] `Rng` (SplitMix64, неизменяемый) — `core/.../combat/Rng.java`
- [ ] T006 `Effect` (sealed: Damage/Heal/Status) и `Technique` — `core/.../content/`
- [ ] T007 `Charm`, `HeroProfile`, `EnemyTemplate` — `core/.../content/`
- [ ] T008 `Combatant`, `ActiveStatus`, `Loadout` — `core/.../combat/`
- [ ] T009 `CombatEvent` (sealed) и `Outcome` — `core/.../combat/`
- [ ] T010 `CombatEngine`: накопитель действий, кулдауны, эффекты, лимит ходов —
      `core/.../combat/CombatEngine.java`
- [ ] T011 `BattleAnalysis`: урон по техникам, пустые кулдауны, стихийное попадание —
      `core/.../combat/BattleAnalysis.java`

**Ворота**: `CombatEngineTest` — победа, поражение, лимит ходов, тай-брейк,
базовая атака при полном кулдауне.

## Phase 3: Контент MVP (US1)

- [ ] T012 JSON: 8 техник, 4 амулета, 3 врага, профиль героя —
      `core/src/main/resources/content/`
- [ ] T013 `ContentLibrary` + `ContentLoader` + валидация —
      `core/.../content/ContentLoader.java`
- [ ] T014 Тест валидации: неизвестная техника у врага, отрицательная скорость —
      `core/src/test/.../ContentLoaderTest.java`

## Phase 4: UI (US1)

- [ ] T015 Модуль `ui` на Compose Desktop — `ui/build.gradle.kts`
- [ ] T016 Экран сборки: 4 техники, 2 амулета, пересчёт характеристик — `ui/src/main/kotlin/.../LoadoutScreen.kt`
- [ ] T017 Экран боя: HP, шкалы действий, лента событий, ускорение — `ui/.../BattleScreen.kt`
- [ ] T018 Итог: исход, seed, разбор, повтор — `ui/.../ResultScreen.kt`
- [ ] T019 Переходы между экранами, тема, запуск — `ui/.../App.kt`

## Phase 5: Детерминизм и баланс (US2, US3)

- [ ] T020 Property-тест: 1000 случайных сборок, одинаковый seed → одинаковый лог —
      `core/src/test/.../DeterminismPropertyTest.java`
- [ ] T021 Симулятор: `--battles N --seed S`, отчёт по проценту побед —
      `sim/.../SimMain.java`
- [ ] T022 Прогон 10 000 боёв, зафиксировать числа в `specs/001-mvp-autobattle/balance.md`

## Проверка

- [ ] T023 `gradlew build` зелёный, симулятор укладывается в 10 секунд на 10 000 боёв
- [ ] T024 Ручной прогон UI: сборка → бой → итог → повтор по seed
