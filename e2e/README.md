# E2E-тест ловушек X-Ray

Запускает настоящий Paper 1.21.4 с плагином и двух ботов mineflayer в режиме выживания:

- **XrayBot** ищет руды в своей клиентской копии мира (это и есть X-Ray) и копает к ближайшей.
  В плоском тестовом мире настоящих руд нет, поэтому всё, что он находит, — фейки-ловушки.
- **LegitMiner** честно копает ветвистую шахту на своём уровне.

```bash
# 1. собрать плагин
./gradlew build
# 2. подготовить рабочую папку сервера
mkdir -p e2e/work/server && cp -r e2e/server-template/. e2e/work/server/
cp build/libs/sentinel-anticheat-*.jar e2e/work/server/plugins/
echo "eula=true" > e2e/work/server/eula.txt
curl -o e2e/work/server/paper.jar "<ссылка на paper-1.21.4 с fill.papermc.io>"
# 3. запустить (по умолчанию 4 минуты, DURATION_MS меняет длительность)
cd e2e && npm install && DURATION_MS=300000 node e2e.js
```

Результаты: `e2e/work/out/server.log` и `e2e/work/out/e2e-result.json` (ловушки и их исходы, алерты,
пути и раскопки ботов).

Ботам не выдаются строительные блоки. mineflayer ставит блок под себя, глядя вверх, и встроенный
чек Scaffold законно его кикает — это мешало бы тесту ловушек.
