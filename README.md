# VoidEventDungeon

Плагин ивентового подземелья для **VoidMain** (Paper 1.21.11, Java 21).

## Сборка
Требуется JDK 21 и Maven 3.9+:
```bash
mvn -B clean package
```
JAR появится в `target/VoidEventDungeon-1.0.0.jar`.

## GitHub Actions
Workflow `.github/workflows/build.yml` собирает проект при push, pull request и вручную. Готовый JAR прикрепляется к артефактам запуска workflow.

## Установка
1. Откройте **Actions → последний успешный запуск → Artifacts** и скачайте JAR.
2. Поместите его в `plugins/`.
3. Запустите Paper 1.21.11 и настройте `plugins/VoidEventDungeon/config.yml`.

## Команды
- `/event` — войти в активный данж.
- `/event info` — статус.
- `/event spawn <world> <x> <y> <z> [style] [layout]`
- `/event start`
- `/event end`

Право администратора: `voideventdungeon.admin`.

## Текущий статус
Репозиторий содержит начальный прототип, а не production-ready релиз. Перед установкой на основной мир необходимо исправить и проверить восстановление блоков, сохранение состояния игрока при смерти/выходе, ловушки, расписание и защиту генерации. Автоматическая сборка проверяет компиляцию, но не заменяет тестирование на сервере.

Основные настройки: `src/main/resources/config.yml`.