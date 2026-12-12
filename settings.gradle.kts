rootProject.name = "nightdelve"

// core — чистая логика игры, без UI и без фреймворков.
// sim  — headless-симулятор для проверки баланса на тысячах боёв.
// Позже: ui (Compose), android, server.
include("core", "sim")
