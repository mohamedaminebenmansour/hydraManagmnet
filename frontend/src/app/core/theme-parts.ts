/**
 * T187: the colours of the PrimeNG pieces HYDRA draws, and no others. The whole theme weighs 109 kB, for 90 pieces we do not have.
 * A new PrimeNG piece needs its line here: `python tools/speed/speed.py` refuses the change without it.
 */
import { HydraPreset } from './theme';
import badge from '@primeuix/themes/aura/badge';
import button from '@primeuix/themes/aura/button';
import checkbox from '@primeuix/themes/aura/checkbox';
import chip from '@primeuix/themes/aura/chip';
import datatable from '@primeuix/themes/aura/datatable';
import datepicker from '@primeuix/themes/aura/datepicker';
import dialog from '@primeuix/themes/aura/dialog';
import drawer from '@primeuix/themes/aura/drawer';
import fileupload from '@primeuix/themes/aura/fileupload';
import iconfield from '@primeuix/themes/aura/iconfield';
import inputnumber from '@primeuix/themes/aura/inputnumber';
import inputtext from '@primeuix/themes/aura/inputtext';
import message from '@primeuix/themes/aura/message';
import multiselect from '@primeuix/themes/aura/multiselect';
import paginator from '@primeuix/themes/aura/paginator';
import progressbar from '@primeuix/themes/aura/progressbar';
import radiobutton from '@primeuix/themes/aura/radiobutton';
import ripple from '@primeuix/themes/aura/ripple';
import select from '@primeuix/themes/aura/select';
import selectbutton from '@primeuix/themes/aura/selectbutton';
import tag from '@primeuix/themes/aura/tag';
import textarea from '@primeuix/themes/aura/textarea';
import toast from '@primeuix/themes/aura/toast';
import togglebutton from '@primeuix/themes/aura/togglebutton';
import toggleswitch from '@primeuix/themes/aura/toggleswitch';
import tooltip from '@primeuix/themes/aura/tooltip';
import virtualscroller from '@primeuix/themes/aura/virtualscroller';

const PARTS = {
  badge, button, checkbox, chip, datatable, datepicker, dialog, drawer, fileupload, iconfield, inputnumber, inputtext, message, multiselect,
  paginator, progressbar, radiobutton, ripple, select, selectbutton, tag, textarea, toast, togglebutton, toggleswitch, tooltip, virtualscroller,
};

/** PrimeNG reads the colours of a piece when the first one is drawn: this comes before. */
export function dress(): void { HydraPreset.components = { ...HydraPreset.components, ...PARTS }; }
