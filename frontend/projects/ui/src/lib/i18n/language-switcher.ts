import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { I18nService, LocaleCode, isSupportedLocale } from './i18n.service';
import { TranslatePipe } from './translate.pipe';

@Component({
  selector: 'ui-language-switcher',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [TranslatePipe],
  templateUrl: './language-switcher.html',
  styleUrl: './language-switcher.scss',
})
export class LanguageSwitcherComponent {
  readonly i18n = inject(I18nService);
  readonly theme = input<'light' | 'dark'>('light');

  onLocaleChange(event: Event): void {
    const value = (event.target as HTMLSelectElement).value;
    if (isSupportedLocale(value)) {
      this.i18n.setLocale(value as LocaleCode);
    }
  }
}
