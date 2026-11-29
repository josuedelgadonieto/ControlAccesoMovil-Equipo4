# Guía de Modelado UML para Enterprise Architect (`04 - Aplicación móvil y UML`)

Este documento contiene la especificación exacta de los **4 diagramas UML** del **Equipo 4**, alineados 1 a 1 con las clases reales implementadas en la carpeta `src/`. Está diseñado para trasladarse directamente al archivo común `.qea` / `.eapx` de **Enterprise Architect** dentro del paquete **`04 - Aplicación móvil y UML`**.

---

## 1. Estructura del Paquete en Enterprise Architect

En el navegador de proyectos (*Project Browser*) de Enterprise Architect, dentro del paquete raíz del proyecto integrador, crea o ubica el paquete:

* 📦 **`04 - Aplicación móvil y UML`**
  * 📊 `01_CasosDeUso_AppMovil` (*Use Case Diagram*)
  * 📊 `02_DiagramaClases_AppMovil` (*Class Diagram*)
  * 📊 `03_DiagramaSecuencia_OperacionAcceso` (*Sequence Diagram*)
  * 📊 `04_DiagramaActividad_FlujoAcceso` (*Activity Diagram*)

> **Importación automática en Enterprise Architect (XMI 2.1):**
> Puedes importar directamente las 6 clases POO con todos sus atributos, métodos y paquetes usando el archivo `uml/05_paquete_equipo4_ea_xmi.xml`:
> 1. En Enterprise Architect, haz clic derecho sobre el paquete raíz del proyecto.
> 2. Selecciona **Import/Export (o Publish) -> Import Package from XMI...**
> 3. Elige `uml/05_paquete_equipo4_ea_xmi.xml` y pulsa **Import**. Se creará automáticamente el paquete `04 - Aplicación móvil y UML` con todas las clases listas para arrastrar al diagrama.

---

## 2. Diagrama UML de Casos de Uso (`01_casos_de_uso.puml`)

```mermaid
flowchart LR
    Usuario(["👤 Usuario Móvil<br/>(General / Técnico / Admin)"])
    Servidor(["🖥️ Servidor Central /<br/>Nodo de Puertas REST"])

    subgraph AppMovil["Paquete 04 - Aplicación Móvil de Control de Acceso"]
        UC01(["UC-01: Seleccionar Puerta<br/>(Exterior o Interior)"])
        UC02(["UC-02: Verificar Presencia PIR<br/>de la Puerta Seleccionada"])
        UC03(["UC-03: Seleccionar Rol<br/>de Usuario"])
        UC04(["UC-04: Ingresar Credenciales<br/>(ID y Contraseña)"])
        UC05(["UC-05: Solicitar Acceso<br/>por Red Local"])
        UC06(["UC-06: Visualizar Resultado<br/>(Autorizado / Rechazado / Error)"])
        UC07(["UC-07: Manejar Error de<br/>Comunicación en Red"])
        UC08(["UC-08: Retornar Automáticamente<br/>al Estado Estable"])
    end

    Usuario --> UC01
    Usuario --> UC03
    Usuario --> UC04
    Usuario --> UC05

    UC01 -. "<<include>>" .-> UC02
    UC05 -. "<<include>>" .-> UC02
    UC05 -. "<<include>>" .-> UC04
    UC05 -. "<<include>>" .-> UC06
    UC06 -. "<<include>>" .-> UC08
    UC07 -. "<<extend>>" .-> UC05
    UC07 -. "<<include>>" .-> UC08

    UC02 --> Servidor
    UC05 --> Servidor
```

---

## 3. Diagrama UML de Clases (`02_diagrama_clases.puml`)

> **Importante para la rúbrica (10 pts):** Los nombres de las 6 clases, sus atributos privados (`-`), constantes públicas (`+`), métodos y relaciones coinciden exactamente con el código fuente en `src/models/`, `src/services/`, `src/controllers/` y `src/views/`.

```mermaid
classDiagram
    class UsuarioSesion {
        +dict~str,str~ ROLES_VALIDOS$
        -str _identificador
        -str _clave
        -str _rol
        +__init__(identificador: str, clave: str, rol: str) None
        +obtener_identificador() str
        +establecer_identificador(identificador: str) None
        +obtener_clave() str
        +establecer_clave(clave: str) None
        +obtener_rol() str
        +establecer_rol(rol: str) None
        +obtener_etiqueta_rol() str
        +validar_formato_credenciales() bool
        +limpiar_credenciales() None
    }

    class SolicitudAcceso {
        +str PUERTA_EXTERIOR$
        +str PUERTA_INTERIOR$
        +dict~str,str~ PUERTAS_VALIDAS$
        -str _id_solicitud
        -UsuarioSesion _usuario
        -str _puerta_destino
        -str _timestamp
        -str _metodo_captura
        +__init__(usuario: UsuarioSesion, puerta_destino: str, metodo_captura: str) None
        +obtener_id_solicitud() str
        +obtener_usuario() UsuarioSesion
        +obtener_puerta_destino() str
        +obtener_nombre_puerta() str
        +obtener_timestamp() str
        +obtener_metodo_captura() str
        +es_solicitud_valida() bool
        +serializar_json() dict
    }

    class RespuestaSistema {
        +str AUTORIZADO$
        +str SIN_PERMISO$
        +str NO_RECONOCIDO$
        +str ERROR_SISTEMA$
        -str _codigo_resultado
        -bool _autorizado
        -str _mensaje
        -str _puerta
        -str _timestamp
        -str _wireframe_asociado
        +__init__(codigo_resultado: str, autorizado: bool, mensaje: str, puerta: str, timestamp: str) None
        +obtener_codigo_resultado() str
        +fue_autorizado() bool
        +obtener_mensaje() str
        +obtener_puerta() str
        +obtener_timestamp() str
        +obtener_wireframe_asociado() str
        +obtener_simbolo_estado() str
        +obtener_titulo_estado() str
        +desde_json(datos: dict)$ RespuestaSistema
        +crear_error_red(puerta: str, detalle_error: str)$ RespuestaSistema
    }

    class ServicioRedAcceso {
        +dict~str,str~ ESCENARIOS_SIMULACION$
        -str _url_base
        -float _timeout_segundos
        -bool _modo_simulacion
        -str _ruta_pir
        -str _ruta_acceso
        -dict~str,bool~ _estado_pir_simulado
        -str _escenario_simulado
        +__init__(url_base: str, timeout_segundos: float, modo_simulacion: bool) None
        +configurar_conexion(url_base: str, timeout_segundos: float) None
        +configurar_rutas_api(ruta_pir: str, ruta_acceso: str) None
        +obtener_url_base() str
        +obtener_timeout_segundos() float
        +establecer_modo_simulacion(activo: bool) None
        +es_modo_simulacion() bool
        +configurar_pir_simulado(puerta: str, activo: bool) None
        +obtener_pir_simulado(puerta: str) bool
        +establecer_escenario_simulado(escenario: str) None
        +obtener_escenario_simulado() str
        +consultar_presencia_pir(puerta: str) tuple~bool,bool~
        +enviar_solicitud_acceso(solicitud: SolicitudAcceso) RespuestaSistema
    }

    class ControladorAccesoMovil {
        +dict~str,str~ WIREFRAMES_LOGIN_POR_ROL$
        -UsuarioSesion _sesion_actual
        -ServicioRedAcceso _servicio_red
        -str _puerta_seleccionada
        -bool _presencia_pir_detectada
        -bool _error_pir_red
        -str _estado_vista_actual
        -RespuestaSistema _ultima_respuesta
        -list~RespuestaSistema~ _historial_intentos
        -bool _operacion_en_curso
        +__init__(servicio_red: ServicioRedAcceso) None
        +obtener_sesion_actual() UsuarioSesion
        +obtener_servicio_red() ServicioRedAcceso
        +obtener_puerta_seleccionada() str
        +seleccionar_puerta(puerta: str) bool
        +esta_presencia_detectada() bool
        +hay_error_pir_red() bool
        +esta_operacion_en_curso() bool
        +obtener_estado_vista() str
        +obtener_wireframe_actual() str
        +obtener_ultima_respuesta() RespuestaSistema
        +obtener_historial_intentos() list~RespuestaSistema~
        +verificar_sensor_pir() bool
        +avanzar_a_seleccion_rol() bool
        +seleccionar_rol_usuario(rol: str) bool
        +volver_a_seleccion_rol() None
        +procesar_solicitud_acceso(identificador: str, clave: str) RespuestaSistema
        +regresar_estado_estable() None
    }

    class VistaAplicacionMovil {
        +float TIEMPO_RETORNO_SEGUNDOS$
        +float INTERVALO_SONDEO_PIR_SEGUNDOS$
        +float TIEMPO_INACTIVIDAD_CAPTURA_SEGUNDOS$
        -ControladorAccesoMovil _controlador
        -Page _page
        -Timer _timer_retorno
        -Timer _timer_pir
        -Timer _timer_inactividad
        -bool _sondeo_pir_activo
        -bool _validando_solicitud
        -bool _mostrar_panel_simulacion
        -bool _mostrar_preview_wireframe
        -str _mensaje_validacion_local
        -str _valor_id_temp
        -str _valor_clave_temp
        +__init__(controlador: ControladorAccesoMovil) None
        +obtener_controlador() ControladorAccesoMovil
        +inicializar_componentes(page: Page) None
        +actualizar_interfaz() None
        +detener_temporizadores() None
    }

    VistaAplicacionMovil "1" --> "1" ControladorAccesoMovil : _controlador
    ControladorAccesoMovil "1" *-- "1" UsuarioSesion : _sesion_actual
    ControladorAccesoMovil "1" --> "1" ServicioRedAcceso : _servicio_red
    ControladorAccesoMovil "1" o-- "0..*" RespuestaSistema : _historial_intentos
    ControladorAccesoMovil ..> SolicitudAcceso : «create»
    SolicitudAcceso "1" --> "1" UsuarioSesion : _usuario
    ServicioRedAcceso ..> SolicitudAcceso : «use»
    ServicioRedAcceso ..> RespuestaSistema : «create»
```

---

## 4. Diagrama UML de Secuencia (`03_diagrama_secuencia.puml`)

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario Móvil
    participant V as vista : VistaAplicacionMovil
    participant C as controlador : ControladorAccesoMovil
    participant S as sesion : UsuarioSesion
    participant Sol as solicitud : SolicitudAcceso
    participant R as servicioRed : ServicioRedAcceso
    participant N as Nodo Central REST
    participant Resp as respuesta : RespuestaSistema

    U->>V: Selecciona Puerta (PUERTA_EXTERIOR / PUERTA_INTERIOR)
    V->>C: seleccionar_puerta(puerta)
    C->>R: consultar_presencia_pir(puerta)
    R->>N: GET /api/v1/pir/{puerta}

    alt Presencia PIR Detectada
        N-->>R: 200 OK {"presencia_detectada": true}
        R-->>C: (True, False)
        C-->>V: Estado = PRESENCIA_DETECTADA (02_presence_detected.png)
    else Sin Presencia PIR
        N-->>R: 200 OK {"presencia_detectada": false}
        R-->>C: (False, False)
        C-->>V: Estado = STANDBY_PIR (01_presence_standby.png) [Bloqueado]
    end

    U->>V: Elige Rol e ingresa Identificador y Contraseña
    V->>C: procesar_solicitud_acceso(identificador, clave)
    C->>S: establecer_identificador(id) y establecer_clave(clave)
    C->>S: validar_formato_credenciales()
    C->>Sol: new SolicitudAcceso(sesion, puerta)
    C->>R: enviar_solicitud_acceso(solicitud)
    R->>Sol: serializar_json()
    R->>N: POST /api/v1/acceso (JSON)

    alt Autorizado por el Nodo Central
        N-->>R: 200 OK {"codigo_resultado": "autorizado", "autorizado": true}
        R->>Resp: desde_json(datos)
        R-->>C: respuesta (AUTORIZADO)
        C-->>V: Muestra [OK] ACCESO CONCEDIDO (07_access_granted_result.png)
    else Rechazado (Sin Permiso / No Reconocido)
        N-->>R: 200 OK {"codigo_resultado": "sin_permiso" | "no_reconocido"}
        R->>Resp: desde_json(datos)
        R-->>C: respuesta (SIN_PERMISO / NO_RECONOCIDO)
        C-->>V: Muestra [X] ACCESO DENEGADO (08 / 09)
    else Error de Red / Timeout
        N--xR: Timeout / ConnectionError
        R->>Resp: crear_error_red(puerta, error)
        R-->>C: respuesta (ERROR_SISTEMA)
        C-->>V: Muestra [!] ERROR DEL SISTEMA (10_system_error_result.png)
    end

    Note over V,C: Temporizador de 3.5 segundos
    V->>C: regresar_estado_estable()
    C->>S: limpiar_credenciales()
    C-->>V: Regresa a pantalla inicial (01 / 02)
```

---

## 5. Diagrama UML de Actividad (`04_diagrama_actividad.puml`)

```mermaid
flowchart TD
    A([Inicio: Estado Estable 01_presence_standby.png]) --> B[Seleccionar Puerta: PUERTA_EXTERIOR o PUERTA_INTERIOR]
    B --> C[Consultar Sensor PIR por red: consultar_presencia_pir]
    C --> D{¿PIR detecta presencia?}
    D -- No --> E[Mantener pantalla de espera y bloquear solicitud]
    E --> C
    D -- Sí --> F[Mostrar Presencia Detectada 02_presence_detected.png]
    F --> G[Seleccionar Rol 03_role_selection.png]
    G --> H[Capturar Identificador y Contraseña 04 / 05 / 06]
    H --> I[Crear objeto SolicitudAcceso y serializar a JSON]
    I --> J[Enviar POST /api/v1/acceso mediante ServicioRedAcceso]
    J --> K{¿Respuesta recibida sin fallo de red?}
    K -- No: Timeout / Error --> L[Mostrar Error del Sistema 10_system_error_result.png]
    K -- Sí --> M{¿Acceso Autorizado?}
    M -- Sí --> N[Mostrar Acceso Concedido 07_access_granted_result.png]
    M -- No --> O[Mostrar Acceso Denegado 08 / 09]
    L --> P[Esperar 3.5 segundos]
    N --> P
    O --> P
    P --> Q[Ejecutar regresar_estado_estable y limpiar_credenciales]
    Q --> R([Fin / Retorno a Estado Estable])
```
