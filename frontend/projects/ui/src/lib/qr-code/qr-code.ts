import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import QRCode from 'qrcode';

interface QrSvgData {
  readonly viewBox: string;
  readonly path: string;
}

@Component({
  selector: 'ui-qr-code',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './qr-code.html',
  styleUrl: './qr-code.scss',
})
export class QrCodeComponent {
  readonly value = input.required<string>();
  readonly size = input<number>(112);
  readonly margin = input<number>(2);
  readonly ariaLabel = input<string>('');

  readonly svgData = computed<QrSvgData | null>(() => {
    const text = this.value().trim();
    if (!text) return null;

    const qr = QRCode.create(text, { errorCorrectionLevel: 'M' });
    const { size, data } = qr.modules;
    const m = Math.max(0, this.margin());
    const total = size + m * 2;
    const parts: string[] = [];

    for (let row = 0; row < size; row++) {
      for (let col = 0; col < size; col++) {
        if (data[row * size + col]) {
          parts.push(`M${col + m} ${row + m}h1v1h-1z`);
        }
      }
    }

    return {
      viewBox: `0 0 ${total} ${total}`,
      path: parts.join(''),
    };
  });
}
