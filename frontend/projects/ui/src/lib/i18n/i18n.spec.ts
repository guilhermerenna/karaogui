import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import enUS from './en-US.json';
import ptBR from './pt-BR.json';
import { I18nService, SUPPORTED_LOCALES, matchBrowserLocale } from './i18n.service';
import { TranslatePipe } from './translate.pipe';
import { LanguageSwitcherComponent } from './language-switcher';

function collectKeys(obj: Record<string, unknown>, prefix = ''): string[] {
  const keys: string[] = [];
  for (const [key, value] of Object.entries(obj)) {
    const full = prefix ? `${prefix}.${key}` : key;
    if (typeof value === 'string') {
      keys.push(full);
    } else if (value && typeof value === 'object') {
      keys.push(...collectKeys(value as Record<string, unknown>, full));
    }
  }
  return keys.sort();
}

@Component({
  selector: 'lib-i18n-test-host',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe, LanguageSwitcherComponent],
  template: `
    <p class="plain">{{ 'phone.home.createGame' | t }}</p>
    <p class="interp">{{ 'phone.lobby.playersHeader' | t:{ count: 4 } }}</p>
    <ui-language-switcher />
  `,
})
class I18nTestHostComponent {
  readonly i18n = inject(I18nService);
}

describe('i18n', () => {
  beforeEach(() => {
    window.localStorage.removeItem('karaogui:locale');
  });

  afterEach(() => {
    window.localStorage.removeItem('karaogui:locale');
  });

  it('keeps en-US.json and pt-BR.json keys in sync', () => {
    expect(collectKeys(ptBR)).toEqual(collectKeys(enUS));
  });

  it('exposes en-US and pt-BR as supported locales', () => {
    expect(SUPPORTED_LOCALES.map((l) => l.code)).toEqual(['en-US', 'pt-BR']);
  });

  it('matches browser locales accurately with fallback to en-US', () => {
    expect(matchBrowserLocale(['pt-BR'])).toBe('pt-BR');
    expect(matchBrowserLocale(['pt'])).toBe('pt-BR');
    expect(matchBrowserLocale(['pt-PT'])).toBe('pt-BR');
    expect(matchBrowserLocale(['en-GB'])).toBe('en-US');
    expect(matchBrowserLocale(['fr-FR'])).toBe('en-US');
    expect(matchBrowserLocale([])).toBe('en-US');
  });

  it('translates keys, interpolates parameters, and falls back to the key when unknown', () => {
    const service = TestBed.inject(I18nService);
    service.setLocale('en-US');

    expect(service.t('common.appName')).toBe('KaraoGUI');
    expect(service.t('phone.lobby.minPlayersWarning', { count: 2 })).toBe(
      'Need at least 3 players to start (2/3).',
    );
    expect(service.t('missing.key')).toBe('missing.key');
  });

  it('persists selected locale in localStorage and updates documentElement.lang', () => {
    const service = TestBed.inject(I18nService);
    service.setLocale('pt-BR');

    expect(service.locale()).toBe('pt-BR');
    expect(window.localStorage.getItem('karaogui:locale')).toBe('pt-BR');
    expect(document.documentElement.lang).toBe('pt-BR');
  });

  it('renders translations with TranslatePipe and switches locale via LanguageSwitcherComponent', () => {
    const fixture = TestBed.createComponent(I18nTestHostComponent);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.plain')?.textContent?.trim()).toBe('Create a game');
    expect(el.querySelector('.interp')?.textContent?.trim()).toBe('Players (4)');

    const select = el.querySelector('select.lang-select') as HTMLSelectElement;
    expect(select).toBeTruthy();
    expect(Array.from(select.options).map((o) => o.value)).toEqual(['en-US', 'pt-BR']);

    select.value = 'pt-BR';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    expect(fixture.componentInstance.i18n.locale()).toBe('pt-BR');
    expect(window.localStorage.getItem('karaogui:locale')).toBe('pt-BR');
    fixture.destroy();
  });
});
