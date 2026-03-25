# TextFileIndexer

Библиотека + простое CLI-приложение для индексации текстовых файлов по словам.

## Требования

- Java 17+

## Сборка

### Windows (PowerShell)

```powershell
.\gradlew.bat build
```

### macOS / Linux (bash)

```bash
./gradlew build
```

## Запуск CLI

### Windows (PowerShell)

```powershell
.\gradlew.bat run
```

### macOS / Linux (bash)

```bash
./gradlew run
```

## Тесты

### Windows (PowerShell)

```powershell
.\gradlew.bat test
```

### macOS / Linux (bash)

```bash
./gradlew test
```

## Использование CLI (пример)

После запуска доступны команды:

- `add <path>` — добавить файл или каталог в индекс
- `search <word>` — найти файлы, содержащие слово
- `exit` — выход

