import { Injectable } from '@angular/core';

export interface DiagnosticoCIE10 {
  codigo: string;
  nombre: string;
  categoria?: string;
}

export interface FarmacoCatalogo {
  principioActivo: string;
  categoria: string;
  dosisComunes: string[];
  frecuenciasComunes: string[];
}

export interface CategoriaAlergias {
  categoria: string;
  codigoClave: string;
  items: string[];
}

export interface SintomaGuia {
  nombre: string;
  codigoClave: string;
  descripcion?: string;
}

@Injectable({
  providedIn: 'root'
})
export class CatalogoClinicoService {

  // 1. Catálogo Internacional CIE-10 (OMS)
  readonly diagnosticosCIE10: DiagnosticoCIE10[] = [
    { codigo: 'I10', nombre: 'Hipertensión esencial (primaria)', categoria: 'Cardiovascular' },
    { codigo: 'E11.9', nombre: 'Diabetes mellitus tipo 2, sin mención de complicación', categoria: 'Endocrinología' },
    { codigo: 'E10.9', nombre: 'Diabetes mellitus tipo 1, sin mención de complicación', categoria: 'Endocrinología' },
    { codigo: 'J45.9', nombre: 'Asma, no especificada', categoria: 'Respiratorio' },
    { codigo: 'E78.5', nombre: 'Dislipidemia, no especificada', categoria: 'Endocrinología' },
    { codigo: 'K21.9', nombre: 'Enfermedad por reflujo gastroesofágico sin esofagitis', categoria: 'Gastroenterología' },
    { codigo: 'F32.9', nombre: 'Episodio depresivo, no especificado', categoria: 'Salud Mental' },
    { codigo: 'F41.9', nombre: 'Trastorno de ansiedad, no especificado', categoria: 'Salud Mental' },
    { codigo: 'E03.9', nombre: 'Hipotiroidismo, no especificado', categoria: 'Endocrinología' },
    { codigo: 'M54.5', nombre: 'Lumbago no especificado', categoria: 'Osteomuscular' },
    { codigo: 'E66.9', nombre: 'Obesidad, no especificada', categoria: 'Nutrición / Endocrino' },
    { codigo: 'N18.9', nombre: 'Enfermedad renal crónica, no especificada', categoria: 'Nefrología' },
    { codigo: 'J44.9', nombre: 'Enfermedad pulmonar obstructiva crónica (EPOC), no especificada', categoria: 'Respiratorio' },
    { codigo: 'I25.9', nombre: 'Enfermedad isquémica crónica del corazón, no especificada', categoria: 'Cardiovascular' },
    { codigo: 'G43.9', nombre: 'Migraña, no especificada', categoria: 'Neurología' },
    { codigo: 'K29.7', nombre: 'Gastritis, no especificada', categoria: 'Gastroenterología' },
    { codigo: 'M19.9', nombre: 'Artrosis, no especificada', categoria: 'Osteomuscular' },
    { codigo: 'K80.2', nombre: 'Cálculo de la vesícula biliar sin colecistitis', categoria: 'Gastroenterología' },
    { codigo: 'N39.0', nombre: 'Infección de vías urinarias, sitio no especificado', categoria: 'Urología / Nefrología' },
    { codigo: 'J06.9', nombre: 'Infección aguda de las vías respiratorias superiores', categoria: 'Respiratorio' }
  ];

  // 2. Catálogo de Alergias Clínicas Categorizadas
  readonly alergiasCategorizadas: CategoriaAlergias[] = [
    {
      categoria: 'Medicamentos',
      codigoClave: 'MED',
      items: [
        'Penicilinas / Betalactámicos',
        'Sulfamidas (Sulfas)',
        'AINEs (Aspirina / Ibuprofeno / Ketorolaco)',
        'Cefalosporinas',
        'Morfina y Derivados Opioides',
        'Dipirona (Metamizol)',
        'Ciprofloxacino / Quinolonas',
        'Anestésicos Locales'
      ]
    },
    {
      categoria: 'Alimentos',
      codigoClave: 'ALI',
      items: [
        'Mariscos y Crustáceos',
        'Maní y Frutos Secos',
        'Proteína de Leche / Lactosa',
        'Gluten / Trigo (Celiaquía)',
        'Huevo',
        'Soya',
        'Pescado'
      ]
    },
    {
      categoria: 'Ambientales y Otros',
      codigoClave: 'AMB',
      items: [
        'Látex',
        'Medio de Contraste Yodado',
        'Picaduras de Himenópteros (Abejas / Avispas)',
        'Ácaros y Polvo',
        'Pólenes de Gramíneas / Árboles',
        'Dermatitis de Contacto (Níquel)'
      ]
    }
  ];

  // 3. Vademécum de Principios Activos con Posología
  readonly vademecum: FarmacoCatalogo[] = [
    {
      principioActivo: 'Ibuprofeno',
      categoria: 'Antiinflamatorio (AINE) / Analgésico',
      dosisComunes: ['400 mg', '600 mg', '200 mg/5mL jarabe'],
      frecuenciasComunes: ['Cada 8 horas (con alimentos)', 'Cada 12 horas', 'SOS (en caso de dolor o inflamación)']
    },
    {
      principioActivo: 'Ketorolaco',
      categoria: 'Analgésico potente (AINE)',
      dosisComunes: ['10 mg', '20 mg', '30 mg/mL inyectable'],
      frecuenciasComunes: ['Cada 8 horas (máx 5 días)', 'SOS (en dolor agudo)', 'Cada 6 horas']
    },
    {
      principioActivo: 'Paracetamol',
      categoria: 'Analgésico / Antipirético',
      dosisComunes: ['500 mg', '1 g', '100 mg/mL gotas'],
      frecuenciasComunes: ['Cada 8 horas', 'Cada 6 horas', 'SOS (en caso de dolor o fiebre)']
    },
    {
      principioActivo: 'Metformina',
      categoria: 'Antidiabético oral',
      dosisComunes: ['500 mg', '850 mg', '1000 mg', 'XR 500 mg', 'XR 850 mg', 'XR 1000 mg'],
      frecuenciasComunes: ['Cada 12 horas', 'Cada 24 horas (noche)', 'Cada 8 horas', 'Con el almuerzo']
    },
    {
      principioActivo: 'Losartán',
      categoria: 'Antihipertensivo (ARA II)',
      dosisComunes: ['25 mg', '50 mg', '100 mg'],
      frecuenciasComunes: ['Cada 12 horas', 'Cada 24 horas (mañana)', 'Cada 24 horas (noche)']
    },
    {
      principioActivo: 'Enalapril',
      categoria: 'Antihipertensivo (IECA)',
      dosisComunes: ['5 mg', '10 mg', '20 mg'],
      frecuenciasComunes: ['Cada 12 horas', 'Cada 24 horas (mañana)']
    },
    {
      principioActivo: 'Atorvastatina',
      categoria: 'Hipolipemiante (Estatina)',
      dosisComunes: ['10 mg', '20 mg', '40 mg', '80 mg'],
      frecuenciasComunes: ['Cada 24 horas (noche)', 'Cada 24 horas (mañana)']
    },
    {
      principioActivo: 'Omeprazol',
      categoria: 'Inhibidor de bomba de protones',
      dosisComunes: ['20 mg', '40 mg'],
      frecuenciasComunes: ['En ayunas (mañana)', 'Cada 12 horas', 'En la noche']
    },
    {
      principioActivo: 'Salbutamol',
      categoria: 'Broncodilatador (Inhalador)',
      dosisComunes: ['100 mcg/dosis (2 puff)', '100 mcg/dosis (4 puff)'],
      frecuenciasComunes: ['Cada 4 a 6 horas', 'SOS (en caso de crisis o disnea)', 'Cada 8 horas']
    },
    {
      principioActivo: 'Amoxicilina',
      categoria: 'Antibiótico (Penicilina)',
      dosisComunes: ['500 mg', '875 mg', '1 g', '500 mg/5mL'],
      frecuenciasComunes: ['Cada 8 horas', 'Cada 12 horas']
    },
    {
      principioActivo: 'Levotiroxina',
      categoria: 'Hormona tiroidea',
      dosisComunes: ['25 mcg', '50 mcg', '75 mcg', '100 mcg', '125 mcg', '150 mcg'],
      frecuenciasComunes: ['En ayunas estricta (mañana)']
    },
    {
      principioActivo: 'Hidroclorotiazida',
      categoria: 'Diurético tiazídico',
      dosisComunes: ['12.5 mg', '25 mg', '50 mg'],
      frecuenciasComunes: ['Cada 24 horas (mañana)']
    },
    {
      principioActivo: 'Aspirina (Ácido Acetilsalicílico)',
      categoria: 'Antiagregante plaquetario',
      dosisComunes: ['100 mg (Cardioprotectora)', '500 mg'],
      frecuenciasComunes: ['Cada 24 horas (con almuerzo)']
    },
    {
      principioActivo: 'Sertralina',
      categoria: 'Antidepresivo (ISRS)',
      dosisComunes: ['25 mg', '50 mg', '100 mg'],
      frecuenciasComunes: ['Cada 24 horas (mañana)', 'Cada 24 horas (noche)']
    },
    {
      principioActivo: 'Clonazepam',
      categoria: 'Benzodiacepina',
      dosisComunes: ['0.5 mg', '1 mg', '2 mg', '2.5 mg/mL gotas'],
      frecuenciasComunes: ['En la noche (al acostarse)', 'Cada 12 horas', 'SOS (en caso de crisis)']
    },
    {
      principioActivo: 'Amlodipino',
      categoria: 'Antihipertensivo (Calcioantagonista)',
      dosisComunes: ['5 mg', '10 mg'],
      frecuenciasComunes: ['Cada 24 horas (mañana)', 'Cada 12 horas']
    }
  ];

  // 4. Síntomas Guía para Anamnesis Rápida
  readonly sintomasGuia: SintomaGuia[] = [
    { nombre: 'Cefalea (Dolor de cabeza)', codigoClave: 'CEF', descripcion: 'Dolor o tensión craneal' },
    { nombre: 'Fiebre / Febrícula', codigoClave: 'FIE', descripcion: 'Temperatura elevada > 37.5°C' },
    { nombre: 'Tos', codigoClave: 'TOS', descripcion: 'Tos seca o productiva' },
    { nombre: 'Dolor Abdominal', codigoClave: 'ABD', descripcion: 'Dolor cólico, epigástrico o difuso' },
    { nombre: 'Náuseas / Vómitos', codigoClave: 'NAU', descripcion: 'Intolerancia digestiva' },
    { nombre: 'Disnea (Dificultad respiratoria)', codigoClave: 'DIS', descripcion: 'Sensación de falta de aire' },
    { nombre: 'Dolor Torácico / Opresión', codigoClave: 'TOR', descripcion: 'Dolor retroesternal o punzante' },
    { nombre: 'Lumbalgia', codigoClave: 'LUM', descripcion: 'Dolor en zona lumbar o espalda' },
    { nombre: 'Mareos / Vértigo', codigoClave: 'MAR', descripcion: 'Inestabilidad o sensación de giro' },
    { nombre: 'Odinofagia (Dolor de garganta)', codigoClave: 'ODI', descripcion: 'Dolor al tragar o faríngeo' },
    { nombre: 'Diarrea', codigoClave: 'DIA', descripcion: 'Aumento en frecuencia o consistencia líquida' },
    { nombre: 'Malestar General / Astenia', codigoClave: 'AST', descripcion: 'Fatiga marcada y mialgias' }
  ];

  // 5. Opciones de Previsión Normalizadas (Salud en Chile)
  readonly previsionesSalud: string[] = [
    'FONASA Tramo A',
    'FONASA Tramo B',
    'FONASA Tramo C',
    'FONASA Tramo D',
    'ISAPRE Banmédica',
    'ISAPRE Colmena',
    'ISAPRE Consalud',
    'ISAPRE CruzBlanca',
    'ISAPRE Nueva Masvida',
    'ISAPRE Vida Tres',
    'PARTICULAR',
    'DIPRECA / CAPREDENA'
  ];

  // 6. Opciones de Género / Sexo Registral
  readonly generosOpciones: { valor: string; label: string }[] = [
    { valor: 'FEMENINO', label: 'Femenino' },
    { valor: 'MASCULINO', label: 'Masculino' },
    { valor: 'NO_BINARIO_OTRO', label: 'No binario / Otro' }
  ];

  // 7. Catálogo de Especialidades Médicas
  readonly especialidadesMedicas: string[] = [
    'Medicina General',
    'Cardiología',
    'Pediatría',
    'Traumatología',
    'Medicina Interna',
    'Cirugía General',
    'Neurología',
    'Ginecología y Obstetricia',
    'Oftalmología',
    'Dermatología',
    'Psiquiatría',
    'Otorrinolaringología',
    'Urología'
  ];

  // Métodos de utilidad para búsqueda
  buscarCIE10(termino?: string): DiagnosticoCIE10[] {
    if (!termino || !termino.trim()) {
      return this.diagnosticosCIE10;
    }
    const t = termino.toLowerCase().trim();
    return this.diagnosticosCIE10.filter(d => 
      d.codigo.toLowerCase().includes(t) || 
      d.nombre.toLowerCase().includes(t) ||
      (d.categoria && d.categoria.toLowerCase().includes(t))
    );
  }

  buscarVademecum(termino: string): FarmacoCatalogo[] {
    if (!termino || !termino.trim()) return this.vademecum;
    const t = termino.toLowerCase().trim();
    return this.vademecum.filter(f => 
      f.principioActivo.toLowerCase().includes(t) || 
      f.categoria.toLowerCase().includes(t)
    );
  }
}
