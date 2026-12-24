import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LanguageSwitcherComponent, TranslatePipe, formatAppVersion } from 'ui';

@Component({
  selector: 'app-home',
  imports: [RouterLink, TranslatePipe, LanguageSwitcherComponent],
  templateUrl: './home.html',
  styleUrl: './home.scss',
})
export class HomeComponent {
  readonly appVersion = formatAppVersion();
}
