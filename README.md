# Distributed Task Battle System

Projekt per lenden **Programim i Distribuar**: aplikacion Java i shperndare ku 4 sherbime te pavarura
komunikojne neper rrjet me **Socket / ServerSocket**, **multithreading** dhe **Java RMI**.

## Struktura e projektit

```
src/
 ├── common/                 -> klasat e perbashketa (i perdorin te gjitha sherbimet)
 │    ├── Message.java            mesazhi qe dergohet ne rrjet (format JSON)
 │    ├── Task.java               task-u (id, type, content, points, timeLimit)
 │    ├── TaskType.java           llojet e task-eve
 │    ├── TaskSolver.java         llogarit pergjigjen e sakte
 │    ├── CoordinatorClient.java  lidhja me coordinator (socket + heartbeat + reconnect)
 │    ├── ScoreboardRemote.java   interface-i RMI
 │    ├── Config.java             portet dhe konfigurimet
 │    └── Log.java                log-et ne console
 ├── coordinator/            -> COORDINATOR / GATEWAY SERVICE (ServerSocket :5000)
 ├── task/                   -> TASK SERVICE (krijon task-et)
 ├── solver/                 -> SOLVER SERVICE (zgjidh task-et, 1 thread per task)
 └── score/                  -> SCORE SERVICE (validon, piket, scoreboard me RMI + file)
```

## Arkitektura

Diagrami si figure: [docs/arkitektura.png](docs/arkitektura.png)

```
        LAPTOP 2                        LAPTOP 1                           LAPTOP 3
 +------------------+         +------------------------+         +-------------------+
 |   TASK SERVICE   |  TASK   |  COORDINATOR / GATEWAY |  TASK   |  SOLVER SERVICE   |
 |  krijon task-e   | ------> |  ServerSocket :5000    | ------> |  (1 ose me shume) |
 |                  | <------ |  1 thread per klient   | <------ |  1 thread / task  |
 +------------------+  INFO,  |  heartbeat monitor     | ANSWER  +-------------------+
          |            ERROR, +------------------------+  RESULT          |
          |            RESULT     |  TASK      ^                          |
          |                       |  ANSWER    |  RESULT                  |
          |                       v            |                          |
          |               +------------------------+                      |
          +---- RMI ----> |     SCORE SERVICE      | <------ RMI ---------+
       getScoreboard()    | validon pergjigjet     |    getScoreboard()
                          | RMI registry :1099     |
                          | scoreboard.txt         |
                          +------------------------+
```

Te gjitha sherbimet lidhen me **Coordinator-in** me socket. Coordinator-i i ruteon mesazhet:

| Mesazhi    | Nga             | Te                                   |
|------------|-----------------|--------------------------------------|
| `REGISTER` | cdo sherbim     | Coordinator (regjistrimi me rol+emer) |
| `HEARTBEAT`| cdo sherbim     | Coordinator (cdo 5 sek, "jam gjalle") |
| `TASK`     | Task Service    | te gjithe Solver-at + Score Service  |
| `ANSWER`   | Solver          | Score Service                        |
| `RESULT`   | Score Service   | Solver-i perkates + Task Service     |
| `INFO` / `ERROR` | Coordinator | klienti                           |

Shembull mesazhi (nje rresht JSON):
```json
{"type":"TASK","id":"T3","taskType":"REVERSE","content":"socket","points":"10","timeLimit":"30"}
```

## Komunikimi me socket

- Coordinator-i hap nje `ServerSocket` ne portin 5000 dhe ne nje loop thirr `accept()`. Per cdo klient
  qe lidhet, `accept()` kthen nje `Socket` te ri.
- Task, Solver dhe Score Service jane klientet: krijojne `new Socket()` dhe lidhen me `connect(IP, 5000)`
  (klasa `CoordinatorClient`).
- Te dhenat dergohen si tekst UTF-8: `PrintWriter.println()` per dergim, `BufferedReader.readLine()` per
  lexim. Cdo mesazh eshte **nje rresht JSON**, keshtu `readLine()` lexon gjithmone nje mesazh te plote.
- Sherbimet nuk lidhen direkt me njera-tjetren: cdo mesazh kalon neper Coordinator, i cili e lexon fushen
  `type` dhe vendos kujt t'ia dergoje (routimi).
- Protokolli: se pari `REGISTER` (roli + emri) -> `REGISTER_OK` ose `REGISTER_FAIL`; pastaj `TASK`, `ANSWER`,
  `RESULT`; `HEARTBEAT` cdo 5 sekonda (Coordinator-i pergjigjet me `HEARTBEAT`); `INFO` / `ERROR` nga Coordinator-i.
- Shkeputja zbulohet ne te dy anet:
  - **Coordinator-i** e zbulon klientin e shkeputur kur `readLine()` kthen `null` (klienti u mbyll), kur del
    `IOException` (lidhja u nderpre), ose nga heartbeat monitor (15 sekonda pa asnje mesazh).
  - **Klienti** e zbulon Coordinator-in e rene kur s'merr asgje per 15 sekonda (`setSoTimeout`), ose kur lidhja
    mbyllet. Atehere provon te lidhet perseri cdo 3 sekonda dhe regjistrohet vete perseri.

## Multithreading

| Ku                         | Thread-at                                                 | Pse                                                       |
|----------------------------|-----------------------------------------------------------|-----------------------------------------------------------|
| Coordinator                | `main` pret ne `accept()`; **1 thread `ClientHandler` per cdo klient** | serveri punon me shume klientet njekohesisht |
| Coordinator                | `heartbeat-monitor`, `console`                            | kontrollon cdo 5s kush s'ka derguar heartbeat; komanda `list` |
| Cdo klient                 | `listener-thread`, `heartbeat-thread` + `main` (menyja)   | menyja nuk bllokohet nga leximi i rrjetit                 |
| Solver                     | thread pool (`newCachedThreadPool`), **1 `TaskWorker` per task** | disa task-e njekohesisht, secili me kohematesin e vet |
| Score Service              | thread-at e RMI + `listener-thread`                       | thirrjet RMI vijne paralelisht me pergjigjet nga socket-i |

Sinkronizimi (qe thread-at mos ta prishin njeri-tjetrin):
- `synchronized send()`: disa thread-a shkruajne ne te njejtin socket; pa kete, mesazhet perzihen.
- `ConcurrentHashMap` per strukturat qe i perdorin disa thread-a (sherbimet e lidhura, task-et ne pritje).
- `pendingTasks.remove()` eshte atomik: nje task pergjigjet vetem njehere, edhe nese useri dhe kohematesi
  veprojne ne te njejtin moment.
- Metodat e `Scoreboard` jane `synchronized`, sepse thirren njekohesisht nga socket-i dhe nga RMI.
- `volatile` per flamujt qe lexohen nga thread-a te tjere (`connected`, `running`, `lastSeen`).

## Mikrosherbimet

Secili sherbim eshte aplikacion i ndare Java me `main` te vetin, ekzekutohet ne proces (dhe laptop) te
vecante dhe ka nje pergjegjesi te vetme:

| Sherbimi              | Pergjegjesia                                                       | Komunikimi                          |
|-----------------------|--------------------------------------------------------------------|-------------------------------------|
| Coordinator / Gateway | regjistron sherbimet, ruteon mesazhet, zbulon shkeputjet, dergon `ERROR` | `ServerSocket` :5000          |
| Task Service          | krijon task-e (ID, type, content, points, time limit)             | Socket -> Coordinator; RMI -> Score |
| Solver Service        | merr task-et, useri i zgjidh, dergon pergjigjen                    | Socket -> Coordinator; RMI -> Score |
| Score Service         | validon pergjigjet, llogarit piket, mban scoreboard-in            | Socket -> Coordinator; RMI server   |

- Sherbimet e njohin vetem Coordinator-in (pattern **API Gateway**), jo njera-tjetren. Prandaj mund te
  shtohet nje Solver i ri pa ndryshuar asgje tek te tjeret.
- Nese bie nje sherbim, te tjeret vazhdojne: Coordinator-i e largon nga lista dhe kthen `ERROR` nese dikush
  ka nevoje per te.
- Te vetmet klasa te perbashketa jane ne `common/` (formati i mesazhit, `Task`, interface-i RMI), pra
  "kontrata" mes sherbimeve.

## Java RMI

- `ScoreboardRemote` (extends `Remote`): `getScoreboard()`, `getPoints(player)`, `reset()`.
- `Scoreboard` (extends `UnicastRemoteObject`): implementimi ne Score Service, eksportohet ne portin fiks 1100.
- Score Service krijon RMI registry ne portin 1099 dhe e regjistron objektin me emrin `Scoreboard`.
- Task Service (opsionet 4, 5) dhe Solver (opsioni 3) bejne `LocateRegistry.getRegistry(IP_score, 1099)`
  dhe `lookup("Scoreboard")`, pastaj e thirrin metoden sikur te ishte lokale.
- `java.rmi.server.hostname` vendoset me IP-ne e laptopit, qe laptopet tjera te marrin adresen e sakte.

## Validimi i pergjigjeve

Score Service e llogarit vete pergjigjen e sakte (`TaskSolver`) dhe kthen nje nga keto statuse:

| Statusi        | Kur                                                         | Piket            |
|----------------|-------------------------------------------------------------|------------------|
| `CORRECT`      | pergjigje e sakte brenda kohes                              | + piket e task-ut |
| `WRONG`        | pergjigje e gabuar (shfaqet edhe pergjigjja e sakte)        | 0                |
| `TIMEOUT`      | pergjigje pas kohes limit (+2s tolerance per rrjetin)       | 0                |
| `DUPLICATE`    | lojtari e ka pergjigjur kete task me pare                   | 0                |
| `UNKNOWN_TASK` | nuk ekziston task me kete ID                                | 0                |

- Koha matet me oren lokale te Score Service (prej kur e mori task-un), keshtu nuk ka nevoje qe oret e
  laptopeve te jene te sinkronizuara.
- Emrin e lojtarit te `ANSWER` e vendos Coordinator-i, jo klienti: askush s'mund te pergjigjet ne emer te tjetrit.

## Kompajllimi

Duhet Java 8 ose me e re.

- **Mac / Linux:** `./build.sh`
- **Windows:** `build.bat`

Klasat krijohen ne folderin `out/`. (Ne IntelliJ: hape folderin, `src` = Sources Root, run secilin `main`.)

## Startimi (secili sherbim ne terminal te vecante)

Rendi: **Coordinator -> Score -> Solver(s) -> Task**

```bash
java -cp out coordinator.CoordinatorService [port]                                   # default 5000
java -cp out score.ScoreService   <IP_coordinator[:port]> <IP_e_ketij_laptopi>
java -cp out solver.SolverService <IP_coordinator[:port]> <emri> <IP_score> [yes|no] # yes = auto mode
java -cp out solver.SolverGui     <IP_coordinator[:port]> <emri> <IP_score>          # Solver me dritare (Swing)
java -cp out task.TaskService     <IP_coordinator[:port]> <IP_score>
```

Nese nuk jepen argumente, programi i pyet ne console (Enter = vlera default).
Coordinator-i e shfaq IP-ne e vet kur startohet, p.sh. `Coordinator started on 192.168.1.5:5000`.
Porti eshte i nevojshem vetem nese Coordinator-i eshte startuar ne port tjeter, p.sh. `192.168.1.5:5001`.

### Shembull me 3 laptopa (te gjithe ne te njejtin WiFi)

| Laptopi | IP (shembull)  | Cka ekzekuton                         |
|---------|----------------|---------------------------------------|
| Laptop 1| 192.168.1.5    | `CoordinatorService` + `ScoreService` |
| Laptop 2| 192.168.1.8    | `TaskService`                         |
| Laptop 3| 192.168.1.12   | `SolverService` (mund edhe 2 solvera) |

```bash
# Laptop 1
java -cp out coordinator.CoordinatorService
java -cp out score.ScoreService localhost 192.168.1.5
# Laptop 3
java -cp out solver.SolverService 192.168.1.5 Arta 192.168.1.5 no
# Laptop 2
java -cp out task.TaskService 192.168.1.5 192.168.1.5
```

Me **2 laptopa**: Laptop 1 = Coordinator + Score + Task, Laptop 2 = Solver.

### Firewall dhe portet
- Ne laptopin e Coordinator/Score duhet te lejohen portet **5000**, **1099** dhe **1100** (ose te klikohet
  "Allow" kur Windows/Mac pyet per Java). Laptopat duhet te jene ne te njejtin rrjet.
- **Mac:** porti 5000 shpesh perdoret nga *AirPlay Receiver*. Nese Coordinator-i shkruan
  `Port 5000 is already in use`, ose fike ate te System Settings > General > AirDrop & Handoff, ose starto
  Coordinator-in ne port tjeter (`java -cp out coordinator.CoordinatorService 5001`) dhe te sherbimet tjera
  jep adresen `IP:5001`.
- Nese laptopi ka VPN ose VirtualBox, IP-ja e gjetur automatikisht mund te jete e gabuar: jepe IP-ne manualisht.

## Skenari per demo

1. Startohet Coordinator, Score, 2 Solver (njeri manual, tjetri `auto`) dhe Task Service.
2. Te Task Service: opsioni **3 (Battle round)** -> dergohen 5 task-e njeheresh.
3. Te Solver shihet qe cdo task merr thread-in e vet (`pool-1-thread-1`, `-2`, ...).
4. Solver-i manual: opsioni **2**, shkruan ID e task-ut dhe pergjigjen -> `CORRECT` ose `WRONG`.
5. Solver-i manual: opsioni **4 (TEST)** e dergon pergjigjen pa kontrollet lokale, qe te shihet se serveri
   (Score Service) e kontrollon vete:
   - ID e nje task-u qe e ka pergjigjur tashme -> `DUPLICATE`
   - ID e nje task-u qe i ka kaluar koha (prit disa sekonda pas `Time is up`) -> `TIMEOUT`
   - ID qe nuk ekziston, p.sh. `T99` -> `UNKNOWN_TASK`
6. Opsioni **4** (Task) / **3** (Solver) -> scoreboard-i merret me **RMI** nga laptopi tjeter.
7. Mbyllet nje Solver (Ctrl+C) -> Coordinator shkruan `DISCONNECTED ...` dhe vazhdon pa problem.
8. Dergohet task pa Solver/Score te lidhur -> Coordinator kthen `ERROR`.
9. Ndalet Coordinator-i dhe startohet perseri -> sherbimet lidhen vete perseri (reconnect). Njejte ndodh
   nese laptopit te Coordinator-it i bie WiFi: pas 15 sekondave klientet e kuptojne dhe presin ta rigjejne.
10. Ristartohet Score Service -> piket lexohen nga `scoreboard.txt` (`Loaded scoreboard from scoreboard.txt`).

## Si plotesohen kerkesat

### Kerkesat teknike

| Kerkesa                                    | Ku ne kod                                                        |
|--------------------------------------------|------------------------------------------------------------------|
| Java Socket                                | `CoordinatorClient` (Task, Solver, Score)                        |
| Java ServerSocket                          | `CoordinatorService.start()`                                     |
| Multithreading                             | `ClientHandler` (thread per klient), `TaskWorker` + thread pool, heartbeat thread-at |
| Client-server                              | Coordinator = server; Task, Solver, Score = klientet             |
| Te pakten 3 sherbime te pavarura           | 4: `coordinator`, `task`, `solver`, `score` – secili me `main` te vetin |
| Komunikim mes 2 laptopave (3 = bonus)      | IP-te jepen si argument; shih shembullin me 3 laptopa            |
| Console logs per ngjarjet e rendesishme    | `Log.java` – `[ora] [SHERBIMI] mesazhi`                          |
| Task me ID, type, content, points, time limit | `Task.java`                                                   |
| Java RMI per scoreboard (opsionale)        | `ScoreboardRemote`, `Scoreboard`, thirrjet ne Task/Solver        |
| JSON (opsionale)                           | `Message.toJson()` / `Message.fromJson()`                        |
| Ruajtja ne file (opsionale)                | `Scoreboard` -> `scoreboard.txt`                                 |
| GUI (opsionale)                            | `SolverGui` (Swing)                                              |

### Kerkesat funksionale

| #  | Kerkesa                                  | Si plotesohet                                                          |
|----|------------------------------------------|------------------------------------------------------------------------|
| 1  | Cdo sherbim startohet vecmas             | 4 programe me `main` te vetin, secili ne terminal te vet               |
| 2  | Lidhja ne te njejtin rrjet               | IP (ose IP:port) si argument; Coordinator-i e shfaq IP-ne e vet        |
| 3  | Task-e nga nje laptop ne tjetrin         | Task Service -> Coordinator -> Solver (`routeTask`)                    |
| 4  | Pergjigje nga laptopi tjeter             | Solver -> Coordinator -> Score Service (`routeAnswer`)                 |
| 5  | Validimi i pergjigjeve te sakta/gabuara  | `ScoreService.checkAnswer()` + `TaskSolver`                            |
| 6  | Perditesimi i scoreboard-it              | `Scoreboard.addCorrect()` / `addWrong()`, `scoreboard.txt`, RMI        |
| 7  | Me shume lidhje me thread-a              | 1 `ClientHandler` per klient, 1 `TaskWorker` per task                  |
| 8  | Shkeputjet pa crash                      | `readLine() == null` / `IOException`, heartbeat monitor, reconnect, `ERROR` |
| 9  | Log-e te qarta ne console                | `Log.java` ne te gjitha sherbimet                                      |
| 10 | Komunikim real mes laptopave             | Skenari per demo me 2 ose 3 laptopa                                    |
