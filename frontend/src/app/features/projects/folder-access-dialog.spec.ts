import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { FolderAccess } from '@app/core/models/folder.model';
import { FolderAccessService } from '@app/core/services/folder-access.service';
import { UserService } from '@app/core/services/user.service';
import { FolderAccessDialogComponent } from './folder-access-dialog.component';

describe('Access to a folder of one chantier', () => {
  const rule = (id: string, roleCode: string): FolderAccess => ({ id, roleCode, userId: null, canRead: true, canUpload: true, canDownload: true, canApprove: false, canDelete: false });

  it('sends only what was changed, and gives nothing to the other roles', () => {
    const api = jasmine.createSpyObj('FolderAccessService', { list: of([rule('1', 'METREUR'), rule('2', 'QA'), rule('3', 'ROLE_MAISON')]), grant: of({}), revoke: of(undefined) });
    TestBed.configureTestingModule({
      imports: [FolderAccessDialogComponent],
      providers: [MessageService, { provide: FolderAccessService, useValue: api }, { provide: UserService, useValue: { list: () => of([]) } }],
    });
    const c = TestBed.createComponent(FolderAccessDialogComponent).componentInstance;
    c.projectId = 'p';
    c.folder = { id: 'f', name: 'Technique', code: '02_TECH' } as never;
    c.loadAccess();
    expect(c.roleOpts()).toContain('ROLE_MAISON');

    c.save();
    expect(api.grant).not.toHaveBeenCalled();
    expect(api.revoke).not.toHaveBeenCalled();

    c.setRolePerm('INGENIEUR', 0, true);
    c.setRolePerm('QA', 0, false);
    c.save();
    expect(api.grant).toHaveBeenCalledOnceWith('p', 'f', jasmine.objectContaining({ roleCode: 'INGENIEUR', canRead: true, canUpload: false }));
    expect(api.revoke).toHaveBeenCalledOnceWith('p', 'f', '2');
  });
});
