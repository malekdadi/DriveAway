import { afterRenderEffect, Directive, ElementRef, inject, input } from '@angular/core';

// Keep the selected link visible when a sidebar becomes a horizontal mobile menu.
@Directive({ selector: 'nav[daActiveNavigation]' })
export class ActiveNavigation {
  readonly section = input.required<string | number>({ alias: 'daActiveNavigation' });

  constructor() {
    const nav: HTMLElement = inject(ElementRef).nativeElement;
    afterRenderEffect((onCleanup) => {
      this.section();
      const selected = nav.querySelector<HTMLElement>('[aria-current="page"], [aria-pressed="true"]');
      if (!selected || typeof ResizeObserver === 'undefined') return;
      const observer = new ResizeObserver(() => {
        if (nav.scrollWidth <= nav.clientWidth) return;
        const item = selected.getBoundingClientRect();
        const box = nav.getBoundingClientRect();
        if (item.left < box.left || item.right > box.right) {
          nav.scrollLeft += item.left - box.left + (item.width - box.width) / 2;
        }
      });
      observer.observe(nav);
      onCleanup(() => observer.disconnect());
    });
  }
}
