import { Pipe, PipeTransform } from '@angular/core';
import { withoutIds } from './journal-source-link';

/** Template form of {@link withoutIds}: `{{ entry.description | withoutIds }}`. */
@Pipe({ name: 'withoutIds' })
export class WithoutIdsPipe implements PipeTransform {
  transform(text: string | null | undefined): string {
    return withoutIds(text);
  }
}
