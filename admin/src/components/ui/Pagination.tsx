import { ChevronLeft, ChevronRight } from 'lucide-react';
import { Button } from './Button';

interface PaginationProps {
  page: number;
  pageSize: number;
  total: number;
  onChange: (page: number) => void;
}

function buildPages(current: number, totalPages: number): number[] {
  if (totalPages <= 7) {
    return Array.from({ length: totalPages }, (_, i) => i + 1);
  }
  const pages = new Set<number>([1, totalPages, current - 1, current, current + 1]);
  const list = [...pages].filter((p) => p >= 1 && p <= totalPages).sort((a, b) => a - b);
  return list;
}

export function Pagination({ page, pageSize, total, onChange }: PaginationProps) {
  const totalPages = Math.max(1, Math.ceil(total / pageSize));
  if (totalPages <= 1) return null;

  const pages = buildPages(page, totalPages);

  return (
    <div className="pagination">
      <span className="pagination-total">共 {total} 条</span>
      <div className="pagination-btns">
        <Button
          variant="ghost"
          className="pagination-btn"
          disabled={page <= 1}
          onClick={() => onChange(page - 1)}
          icon={<ChevronLeft size={16} />}
          aria-label="上一页"
        />
        {pages.map((p, idx) => {
          const prev = idx > 0 ? pages[idx - 1] : p - 1;
          const gap = p - prev > 1;
          return (
            <span key={p} className="pagination-item-wrap">
              {gap && <span className="pagination-ellipsis">…</span>}
              <button
                type="button"
                className={`pagination-item${p === page ? ' active' : ''}`}
                onClick={() => onChange(p)}
              >
                {p}
              </button>
            </span>
          );
        })}
        <Button
          variant="ghost"
          className="pagination-btn"
          disabled={page >= totalPages}
          onClick={() => onChange(page + 1)}
          icon={<ChevronRight size={16} />}
          aria-label="下一页"
        />
      </div>
    </div>
  );
}
