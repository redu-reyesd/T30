# T30 Android Port — Strategy

Goal: turn the OBD2 coolant-temp monitor into an Android app with real
gauges, while keeping (and improving) the voice alarm.

## 1. Architecture

```
┌─────────────────────────────────────────────┐
│ Android app (Kotlin)                        │
│                                             │
│  ScannerClient ──► TcpSocket (192.168.0.10:35000)
│       │              auto-reconnect, CRLF    │
│       ▼                                     │
│  PidParser (0105/010C/010D/ATRV)  ◄── port of main.py logic
│       │                                     │
│       ├─► Gauge UI (live dials)             │
│       └─► AlertEngine ──► TextToSpeech      │
│              (thresholds + hysteresis)      │
└─────────────────────────────────────────────┘
```

Key decision: **native Kotlin**, not a webview/Python port. Reasons:
- TextToSpeech is built into Android (no pyttsx3 equivalent needed)
- Sockets + foreground service for reliable background polling
- Gauges render smoothly with Canvas; no bridge overhead

## 2. Components to port from main.py

| main.py piece            | Android equivalent                          |
|--------------------------|---------------------------------------------|
| socket.connect(192.168.0.10:35000) | `ScannerClient` with OkHttp/raw socket + retry/backoff |
| enviar_cmd (CRLF + recv) | Same framing: send `cmd\r`, read until timeout |
| ATZ/ATE0/ATL0/ATSP3 init | `initProtocol()` on connect                 |
| 0105 temp decode         | `PidParser` unit-testable pure functions    |
| 010C RPM, 010D speed     | Same, plus ATRV voltage                     |
| while True loop          | Coroutine polling every ~1s in foreground service |

## 3. Gauges (UI)

- **Coolant temp**: 40–150 °C dial, green→amber→red zones, redline at 95+
- **RPM**: 0–8000 tach, redline ~6500
- **Speed**: 0–180 km/h
- **Battery**: 10–16 V bar (low-voltage warning < 11.5 V)
- Big numeric readout under each dial (current value always visible)

## 4. Voice alarm (improved per request)

- Threshold: temp > 95 °C (configurable in settings)
- **Message includes the current value**:
  "Warning: coolant temperature is critical. Current temperature 103 degrees"
- Hysteresis: re-arm only after temp drops below 90 °C (no spam)
- Cooldown: max one announcement per 60 s even if still critical
- TTS via Android `TextToSpeech`, volume forced to max during alert

## 5. Project setup

- Android Studio, Kotlin, minSdk 26, Material 3
- Deps: Coroutines, no heavy frameworks needed
- Permissions: INTERNET (WiFi scanner is on local network)
- Foreground service with notification ("T30 monitor active") so polling
  survives screen-off

## 6. Milestones

1. **M1**: ScannerClient + PidParser with unit tests (feed recorded hex
   responses from the real car/scanner)
2. **M2**: UI with static gauges wired to a fake data source
3. **M3**: Live polling loop + foreground service
4. **M4**: TTS alerts with hysteresis + settings screen (thresholds, IP)
5. **M5**: On-car test session with the Steren scanner at 192.168.0.10

## Open questions

- Same WiFi network only? (Scanner is AP-mode 192.168.0.10 — phone must
  join that AP or the scanner's AP; decide connection UX)
- Store trip data / history? (SQLite later, not in v1)
- More PIDs later: fuel trim, O2 sensors, DTC codes (0101/014x)