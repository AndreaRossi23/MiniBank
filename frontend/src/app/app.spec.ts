import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';

describe('App', () => {
  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient()],
    }).compileComponents();
  });

  it('senza login mostra il link per accedere', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const testo = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(testo).toContain('Accedi');
    expect(testo).not.toContain('I miei conti');
  });

  it('con un token mostra le pagine riservate', async () => {
    sessionStorage.setItem('minibank.token', 'token-di-prova');
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('I miei conti');
  });
});
