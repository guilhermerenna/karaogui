import { TestBed } from '@angular/core/testing';
import { QrCodeComponent } from './qr-code';

describe('QrCodeComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [QrCodeComponent],
    }).compileComponents();
  });

  it('renders a crisp SVG QR code for a join URL', () => {
    const fixture = TestBed.createComponent(QrCodeComponent);
    fixture.componentRef.setInput('value', 'https://karaogui.duckdns.org/join?code=ABC123');
    fixture.componentRef.setInput('size', 112);
    fixture.detectChanges();

    const svg = fixture.nativeElement.querySelector('svg.qr-svg') as SVGElement | null;
    expect(svg).toBeTruthy();
    expect(svg?.getAttribute('width')).toBe('112');
    expect(svg?.getAttribute('height')).toBe('112');

    const path = svg?.querySelector('path');
    expect(path?.getAttribute('d')?.length).toBeGreaterThan(0);
    fixture.destroy();
  });

  it('does not render an SVG when value is empty', () => {
    const fixture = TestBed.createComponent(QrCodeComponent);
    fixture.componentRef.setInput('value', '   ');
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('svg')).toBeNull();
    fixture.destroy();
  });
});
