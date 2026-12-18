import socket
import time
import pyttsx3

# 1. Conectar al escáner Wi-Fi Steren
s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
s.connect(("192.168.0.10", 35000))
s.settimeout(2.0)
engine = pyttsx3.init()

# Optional: Adjust speaking rate (default is ~200) and volume (0.0 to 1.0)
engine.setProperty('rate', 175)
engine.setProperty('volume', 1.0)

# 2. Función auxiliar para enviar comandos y leer la respuesta
def enviar_cmd(cmd, espera=0.25):
    s.send((cmd + "\r").encode())
    time.sleep(espera)
    try:
        return s.recv(1024).decode(errors="ignore").strip()
    except socket.timeout:
        return ""

# 3. Inicializar el protocolo ISO 9141-2 de la Nissan X-Trail T30
print("Inicializando escáner...")
enviar_cmd("ATZ", 1.0)
enviar_cmd("ATE0")
enviar_cmd("ATL0")
enviar_cmd("ATSP3")
print("Listo. Leyendo sensores...\n")

# 4. Función para leer todos los sensores
def leer_sensores():
    datos = {}

    # Temperatura (0105 -> busca "4105")
    r_temp = enviar_cmd("0105").replace(" ", "")
    if "4105" in r_temp:
        i = r_temp.index("4105")
        datos["temp_c"] = int(r_temp[i+4:i+6], 16) - 40

    # Velocidad (010D -> busca "410D")
    r_vel = enviar_cmd("010D").replace(" ", "")
    if "410D" in r_vel:
        i = r_vel.index("410D")
        datos["velocidad_kmh"] = int(r_vel[i+4:i+6], 16)

    # RPM (010C -> busca "410C")
    r_rpm = enviar_cmd("010C").replace(" ", "")
    if "410C" in r_rpm:
        i = r_rpm.index("410C")
        a = int(r_rpm[i+4:i+6], 16)
        b = int(r_rpm[i+6:i+8], 16)
        datos["rpm"] = ((a * 256) + b) // 4

    # Voltaje Batería (ATRV -> responde directo ej. "14.1V")
    r_volt = enviar_cmd("ATRV").replace(">", "").strip()
    if r_volt:
        datos["bateria"] = r_volt

    return datos

# 5. Bucle principal
while True:
    datos = leer_sensores()
    if datos:
        print(f"Lectura ECU: {datos}")
        try:
            if datos.get("temp_c", 0) > 95:
                t = datos.get("temp_c")
                msg = (f"Warning: coolant temperature is critical. "
                       f"Current temperature {t} degrees Celsius") if t is not None else \
                      "Warning: coolant temperature is critical"
                engine.say(msg)
                time.sleep(4)
                engine.runAndWait()

        except Exception:
            pass
    else:
        print("Esperando respuesta de la ECU...")

time.sleep(1)

