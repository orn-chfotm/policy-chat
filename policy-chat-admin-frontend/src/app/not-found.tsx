import Link from 'next/link';

export default function NotFoundPage() {
  return (
    <div className="m-auto space-y-4 p-8 text-center">
      <p className="font-medium">찾는 내용이 없습니다.</p>
      <Link href="/boards" className="text-sm text-primary underline">문서 관리로 가기</Link>
    </div>
  );
}
