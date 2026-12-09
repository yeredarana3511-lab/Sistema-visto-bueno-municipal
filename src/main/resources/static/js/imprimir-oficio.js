function imprimirOficio(elementId) {
    const elemento = document.getElementById(elementId);
    if (!elemento) return;
    const ventanaImpresion = window.open('', '_blank', 'height=800,width=900');
    if (!ventanaImpresion) {
        alert('Permite las ventanas emergentes de este sitio para imprimir el oficio.');
        return;
    }
    ventanaImpresion.document.write('<!DOCTYPE html><html><head><meta charset="UTF-8"><title>Formato Oficial - Gobierno de Tonalá</title>');
    ventanaImpresion.document.write('<link rel="stylesheet" href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css">');
    ventanaImpresion.document.write(`<style>
        @page { size: letter portrait; margin: 10mm; }
        body {
            margin: 0;
            font-family: Arial, sans-serif;
            font-size: 10pt;
            line-height: 1.25;
            color: #212529;
        }
        .hoja-oficio {
            width: 195.9mm;
            overflow-wrap: anywhere;
        }
        .alto-util-oficio {
            position: absolute;
            visibility: hidden;
            /* Alto de carta menos los márgenes de 10 mm y 2 mm de holgura. */
            height: 257.4mm;
        }
        .documento-oficio {
            width: 195.9mm;
            display: flow-root;
            margin-inline: auto;
        }
        .no-print { display: none !important; }
        .p-3, .p-4 { padding: 7px !important; }
        .pb-3, .pt-3 { padding-top: 5px !important; padding-bottom: 5px !important; }
        .mb-3, .my-2, .my-3 { margin-bottom: 6px !important; }
        .my-2, .my-3 { margin-top: 6px !important; }
        .mt-4 { margin-top: 7px !important; }
        .badge { white-space: normal; }
        .badge.fs-6 { font-size: 9pt !important; }
        .row { --bs-gutter-y: .25rem; }
        .col-sm-6 { flex: 0 0 auto; width: 50%; }
        img { max-height: 38px !important; max-width: 100%; }
        .contenido-oficio, .contenido-oficio div, .contenido-oficio p {
            line-height: 1.2 !important;
        }
        .contenido-oficio > div > div,
        .contenido-oficio div[style*="padding"] {
            padding: 6px 10px !important;
        }
        .contenido-oficio p { margin-bottom: 6px !important; }
        .contenido-oficio table { margin-top: 4px !important; margin-bottom: 4px !important; }
        .contenido-oficio td, .contenido-oficio th { padding: 3px 6px !important; }
        .contenido-oficio div[style*="margin-top"] { margin-top: 7px !important; }
        .firma-cedula, .contenido-oficio tr { break-inside: avoid; }
        @media print {
            body {
                -webkit-print-color-adjust: exact;
                print-color-adjust: exact;
            }
        }
    </style>`);
    ventanaImpresion.document.write('</head><body><main class="hoja-oficio">');
    ventanaImpresion.document.write('<div class="alto-util-oficio" aria-hidden="true"></div><article class="documento-oficio">');
    ventanaImpresion.document.write(elemento.outerHTML);
    ventanaImpresion.document.write('</article></main></body></html>');
    ventanaImpresion.addEventListener('afterprint', () => ventanaImpresion.close(), { once: true });
    ventanaImpresion.addEventListener('load', () => {
        const documento = ventanaImpresion.document.querySelector('.documento-oficio');
        const guia = ventanaImpresion.document.querySelector('.alto-util-oficio');
        const altoUtil = guia.getBoundingClientRect().height;
        const altoDocumento = documento.getBoundingClientRect().height;
        if (altoDocumento > altoUtil) {
            documento.style.zoom = altoUtil / altoDocumento;
        }
        ventanaImpresion.focus();
        ventanaImpresion.print();
    }, { once: true });
    ventanaImpresion.document.close();
}
