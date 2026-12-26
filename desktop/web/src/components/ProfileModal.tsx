import { Check, Pencil, Plus, RotateCcw, Trash2, X } from 'lucide-react';
import { useState } from 'react';
import { ProfileSummary } from '../domain/types';

interface ProfileModalProps {
  profiles: ProfileSummary[];
  activeProfileId: number;
  onClose: () => void;
  onSwitch: (profileId: number) => void;
  onCreate: (name: string, note: string) => void;
  onUpdate: (profileId: number, name: string, note: string) => void;
  onReset: (profileId: number) => void;
  onDelete: (profileId: number) => void;
}

export function ProfileModal({
  profiles,
  activeProfileId,
  onClose,
  onSwitch,
  onCreate,
  onUpdate,
  onReset,
  onDelete,
}: ProfileModalProps) {
  const [newName, setNewName] = useState('');
  const [newNote, setNewNote] = useState('');
  const [editingId, setEditingId] = useState<number | null>(null);
  const [editName, setEditName] = useState('');
  const [editNote, setEditNote] = useState('');
  const [confirmReset, setConfirmReset] = useState<ProfileSummary | null>(null);
  const [confirmDelete, setConfirmDelete] = useState<ProfileSummary | null>(null);

  const handleCreate = () => {
    const name = newName.trim();
    if (!name) return;
    onCreate(name, newNote.trim());
    setNewName('');
    setNewNote('');
    onClose();
  };

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal-card" style={{ maxWidth: 520, width: '92vw' }} onClick={(e) => e.stopPropagation()}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', marginBottom: 14 }}>
          <div>
            <h3 style={{ fontSize: 18, fontWeight: 600 }}>切换与管理学生档案</h3>
            <p style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>
              所有学生共享词库，学习进度与错题本完全独立
            </p>
          </div>
          <button className="btn-icon" onClick={onClose} title="关闭">
            <X size={18} />
          </button>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 8, maxHeight: 280, overflowY: 'auto', paddingRight: 2 }}>
          {profiles.map((p) => {
            const isActive = p.id === activeProfileId;
            const isEditing = editingId === p.id;
            const initial = p.name.trim().charAt(0) || '学';

            if (isEditing) {
              return (
                <div
                  key={p.id}
                  style={{
                    border: '1px solid var(--primary)',
                    background: 'var(--primary-container)',
                    borderRadius: 14,
                    padding: 12,
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 8,
                  }}
                >
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                    <input
                      className="input"
                      placeholder="姓名 / 昵称"
                      value={editName}
                      onChange={(e) => setEditName(e.target.value)}
                      autoFocus
                    />
                    <input
                      className="input"
                      placeholder="班级或备注（选填）"
                      value={editNote}
                      onChange={(e) => setEditNote(e.target.value)}
                    />
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
                    <button className="btn btn-ghost" style={{ fontSize: 12 }} onClick={() => setEditingId(null)}>
                      取消
                    </button>
                    <button
                      className="btn btn-primary"
                      style={{ padding: '6px 14px', fontSize: 12 }}
                      disabled={!editName.trim()}
                      onClick={() => {
                        onUpdate(p.id, editName.trim(), editNote.trim());
                        setEditingId(null);
                      }}
                    >
                      保存
                    </button>
                  </div>
                </div>
              );
            }

            return (
              <div
                key={p.id}
                className={`profile-row ${isActive ? 'active' : ''}`}
                onClick={() => {
                  onSwitch(p.id);
                  onClose();
                }}
              >
                <div className={`profile-avatar ${isActive ? 'active' : ''}`}>{initial}</div>
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                    <span style={{ fontWeight: isActive ? 600 : 500, fontSize: 14 }}>{p.name}</span>
                    {isActive && <Check size={14} color="var(--primary)" />}
                    {p.note && <span className="tag" style={{ fontSize: 11 }}>{p.note}</span>}
                  </div>
                  <div style={{ fontSize: 12, color: p.mistakeWords > 0 ? 'var(--mistake)' : 'var(--text-secondary)', marginTop: 2 }}>
                    已学 {p.learnedWords} · 掌握 {p.masteredWords} · 错题 {p.mistakeWords}
                  </div>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 2 }} onClick={(e) => e.stopPropagation()}>
                  <button
                    className="btn-icon"
                    title="编辑姓名/备注"
                    onClick={() => {
                      setEditingId(p.id);
                      setEditName(p.name);
                      setEditNote(p.note);
                    }}
                  >
                    <Pencil size={14} />
                  </button>
                  <button className="btn-icon" title="清空进度" onClick={() => setConfirmReset(p)}>
                    <RotateCcw size={14} />
                  </button>
                  <button
                    className="btn-icon"
                    title={profiles.length <= 1 ? '至少保留一个档案' : '删除档案'}
                    disabled={profiles.length <= 1}
                    style={{ opacity: profiles.length <= 1 ? 0.35 : 1 }}
                    onClick={() => setConfirmDelete(p)}
                  >
                    <Trash2 size={14} color={profiles.length > 1 ? 'var(--mistake)' : undefined} />
                  </button>
                </div>
              </div>
            );
          })}
        </div>

        <div className="divider" />

        <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 8 }}>新建学生档案</div>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginBottom: 10 }}>
          <input
            className="input"
            placeholder="姓名 / 昵称（如：同学 A）"
            value={newName}
            onChange={(e) => setNewName(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && handleCreate()}
          />
          <input
            className="input"
            placeholder="班级或备注（选填，如：高二 3 班）"
            value={newNote}
            onChange={(e) => setNewNote(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && handleCreate()}
          />
        </div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <button className="btn btn-outline" onClick={onClose}>
            关闭
          </button>
          <button className="btn btn-primary" disabled={!newName.trim()} onClick={handleCreate}>
            <Plus size={15} />
            创建并切换
          </button>
        </div>

        {confirmReset && (
          <div className="modal-backdrop" style={{ zIndex: 220 }} onClick={() => setConfirmReset(null)}>
            <div className="modal-card" style={{ maxWidth: 380 }} onClick={(e) => e.stopPropagation()}>
              <h4 style={{ fontSize: 16, fontWeight: 600, marginBottom: 8 }}>
                清空「{confirmReset.name}」的进度？
              </h4>
              <p style={{ fontSize: 13, color: 'var(--text-secondary)', marginBottom: 16 }}>
                将清空该学生的学习记录、已学进度和错题本；词库内容和其他学生的记录不受影响。
              </p>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
                <button className="btn btn-outline" onClick={() => setConfirmReset(null)}>
                  取消
                </button>
                <button
                  className="btn btn-primary"
                  style={{ background: 'var(--mistake)' }}
                  onClick={() => {
                    onReset(confirmReset.id);
                    setConfirmReset(null);
                  }}
                >
                  确认清空
                </button>
              </div>
            </div>
          </div>
        )}

        {confirmDelete && (
          <div className="modal-backdrop" style={{ zIndex: 220 }} onClick={() => setConfirmDelete(null)}>
            <div className="modal-card" style={{ maxWidth: 380 }} onClick={(e) => e.stopPropagation()}>
              <h4 style={{ fontSize: 16, fontWeight: 600, marginBottom: 8 }}>
                删除档案「{confirmDelete.name}」？
              </h4>
              <p style={{ fontSize: 13, color: 'var(--text-secondary)', marginBottom: 16 }}>
                删除后该学生的学习进度和错题本将一并移除，共享词库与其他学生记录不受影响。
              </p>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
                <button className="btn btn-outline" onClick={() => setConfirmDelete(null)}>
                  取消
                </button>
                <button
                  className="btn btn-primary"
                  style={{ background: 'var(--mistake)' }}
                  onClick={() => {
                    onDelete(confirmDelete.id);
                    setConfirmDelete(null);
                  }}
                >
                  确认删除
                </button>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
