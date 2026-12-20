package app.microlab.esp.data

import java.util.UUID

data class ProjectTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val files: List<ProjectFile>,
)

object Templates {
    private const val BOOT_PY = """# boot.py — executado uma vez a cada reinício, antes do main.py.
# Use para configurações iniciais (ex.: rede, frequência da CPU, pinos).
"""

    private const val BLINK_PY = """# Pisca o LED onboard da ESP32-C3 Super Mini (GPIO 8, ativo em nível baixo).
# Pare com Ctrl-C no console ou pelo botão "Parar".
from machine import Pin
import time

led = Pin(8, Pin.OUT)

print("Piscando o LED onboard (GPIO 8)...")
try:
    while True:
        led.value(0)   # liga o LED
        time.sleep(0.5)
        led.value(1)   # desliga o LED
        time.sleep(0.5)
except KeyboardInterrupt:
    led.value(1)       # garante o LED apagado ao parar
    print("Pisca LED interrompido.")
"""

    private const val HELLO_PY = """# Olá, MicroPython! Mostra informações da placa e conta até 5.
import sys
import os
import machine
import time

print("Olá! Eu sou uma", os.uname().machine)
print(sys.version)
print("ID único:", ":".join("{:02X}".format(b) for b in machine.unique_id()))

for i in range(5):
    print("Contando:", i)
    time.sleep(0.4)

print("Pronto!")
"""

    private const val ADC_PY = """# Leitura analógica no GPIO 0 (ADC1 da ESP32-C3).
# Valores brutos de 0 a 65535; tensão aproximada de 0 a 3,3 V.
from machine import Pin, ADC
import time

adc = ADC(Pin(0))
adc.atten(ADC.ATTN_11DB)

print("Lendo o ADC do GPIO 0...")
while True:
    bruto = adc.read_u16()
    tensao = bruto / 65535 * 3.3
    print("ADC GPIO0: {:5d}  |  {:.2f} V".format(bruto, tensao))
    time.sleep(0.5)
"""

    private const val I2C_PY = """# Scanner I2C usando GPIO 8 (SDA) e GPIO 9 (SCL) da ESP32-C3 Super Mini.
from machine import Pin, SoftI2C
import time

i2c = SoftI2C(scl=Pin(9), sda=Pin(8), freq=100000)

print("Escaneando o barramento I2C (SCL=GPIO9, SDA=GPIO8)...")
while True:
    achados = i2c.scan()
    if achados:
        print("Dispositivos encontrados:", [hex(endereco) for endereco in achados])
    else:
        print("Nenhum dispositivo I2C encontrado.")
    time.sleep(2)
"""

    private const val MULTI_PY = """# Projeto para uma ou mais ESP32-C3.
# Ao enviar, cada placa recebe um device_config.py com ALIAS e ROLE
# definidos na aba "Placas" do projeto.
import time
from machine import Pin

try:
    import device_config as cfg
    alias, role = cfg.ALIAS, cfg.ROLE
except ImportError:
    alias, role = "placa", "principal"

print("Olá! Eu sou", alias, "e meu papel é", role)

led = Pin(8, Pin.OUT)
intervalos = {"mestre": 1.0, "sensor": 0.4, "atuador": 0.15}
intervalo = intervalos.get(role.lower(), 0.7)

while True:
    led.value(0)
    time.sleep(intervalo)
    led.value(1)
    time.sleep(intervalo)
    print("[{}] papel={} ativo".format(alias, role))
"""

    private const val BLANK_PY = """# Novo projeto MicroPython
print("Olá da ESP32-C3!")
"""

    val all: List<ProjectTemplate> = listOf(
        ProjectTemplate(
            id = "blink",
            title = "Pisca LED onboard",
            subtitle = "Acende e apaga o LED (GPIO 8) a cada 0,5 s",
            badge = "LED",
            files = listOf(
                ProjectFile("main.py", BLINK_PY),
                ProjectFile("boot.py", BOOT_PY),
            ),
        ),
        ProjectTemplate(
            id = "hello",
            title = "Olá, MicroPython",
            subtitle = "Mostra versão, chip e ID único da placa",
            badge = "Py",
            files = listOf(
                ProjectFile("main.py", HELLO_PY),
                ProjectFile("boot.py", BOOT_PY),
            ),
        ),
        ProjectTemplate(
            id = "adc",
            title = "Leitor analógico (ADC)",
            subtitle = "Lê uma tensão de 0 a 3,3 V no GPIO 0",
            badge = "ADC",
            files = listOf(
                ProjectFile("main.py", ADC_PY),
                ProjectFile("boot.py", BOOT_PY),
            ),
        ),
        ProjectTemplate(
            id = "i2c",
            title = "Scanner I2C",
            subtitle = "Procura sensores e módulos I2C em GPIO 8/9",
            badge = "I²C",
            files = listOf(
                ProjectFile("main.py", I2C_PY),
                ProjectFile("boot.py", BOOT_PY),
            ),
        ),
        ProjectTemplate(
            id = "multi",
            title = "Multi-placa (papéis)",
            subtitle = "Cada placa usa seu ALIAS e ROLE para se comportar diferente",
            badge = "1+N",
            files = listOf(
                ProjectFile("main.py", MULTI_PY),
                ProjectFile("boot.py", BOOT_PY),
            ),
        ),
        ProjectTemplate(
            id = "blank",
            title = "Em branco",
            subtitle = "Comece do zero com um main.py mínimo",
            badge = "Novo",
            files = listOf(
                ProjectFile("main.py", BLANK_PY),
                ProjectFile("boot.py", BOOT_PY),
            ),
        ),
    )

    fun byId(id: String): ProjectTemplate = all.firstOrNull { it.id == id } ?: all.last()

    fun createProject(name: String, description: String, templateId: String): Project {
        val now = System.currentTimeMillis()
        return Project(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { "Projeto sem nome" },
            description = description.trim(),
            files = byId(templateId).files,
            devices = emptyList(),
            createdAt = now,
            updatedAt = now,
        )
    }

    fun defaultProject(): Project = createProject(
        name = "Pisca LED onboard",
        description = "Exemplo pronto: acende e apaga o LED da ESP32-C3 Super Mini (GPIO 8).",
        templateId = "blink",
    )

    /** Snippets rápidos para inserir no editor. */
    val snippets: List<Pair<String, String>> = listOf(
        "Piscar LED" to """from machine import Pin
import time

led = Pin(8, Pin.OUT)
led.value(0); time.sleep(0.5); led.value(1)
""",
        "Ler ADC" to """from machine import Pin, ADC

adc = ADC(Pin(0))
adc.atten(ADC.ATTN_11DB)
print("ADC GPIO0:", adc.read_u16())
""",
        "Escanear I2C" to """from machine import Pin, SoftI2C

i2c = SoftI2C(scl=Pin(9), sda=Pin(8), freq=100000)
print([hex(endereco) for endereco in i2c.scan()])
""",
        "Info da placa" to """import sys, os, machine
print(os.uname().machine, sys.version)
print("ID:", ":".join("{:02X}".format(b) for b in machine.unique_id()))
""",
    )
}
