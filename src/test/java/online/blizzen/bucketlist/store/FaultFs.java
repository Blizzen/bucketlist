package online.blizzen.bucketlist.store;

import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.nio.file.spi.FileSystemProvider;
import java.util.*;

/**
 * The real file system behind a counter: every file operation is a numbered step, and one step
 * can be made to fail once (a lock held by a virus scanner, a full disk) or to be the last thing
 * that ever happens (the process is killed; a write in progress stays half done).
 */
public final class FaultFs extends FileSystemProvider {

	static final class Killed extends Error {
		Killed(String at) {
			super(at);
		}
	}

	private enum Mode { NONE, KILL, FAIL_ONCE }

	private final FileSystemProvider real = FileSystems.getDefault().provider();
	private final Fs fs = new Fs();
	final List<String> log = new ArrayList<>();
	private Mode mode = Mode.NONE;
	private int at;
	/** Every operation on a path accepted by this test fails until it is cleared. */
	public java.util.function.BiPredicate<String, Path> broken = (op, p) -> false;
	private boolean dead;

	/** Lets the process die at the given step. */
	void kill(int step) {
		mode = Mode.KILL;
		at = step;
	}

	void failOnce(int step) {
		mode = Mode.FAIL_ONCE;
		at = step;
	}

	/** Set to give temporary files names of their own, as another process would. */
	String processName;

	private Path own(Path p) {
		Path d = un(p);
		String name = d.getFileName().toString();
		return processName != null && name.endsWith(".tmp") ? d.resolveSibling(name + processName) : d;
	}

	public Path wrap(Path p) {
		return p == null ? null : new P(p);
	}

	private static Path un(Path p) {
		return p instanceof P w ? w.d : p;
	}

	/** Returns true if the operation should be done halfway, then {@link #die}. */
	private boolean step(String op, Path p) throws IOException {
		if (dead) {
			throw new Killed("already dead");
		}
		String what = op + " " + un(p).getFileName();
		log.add(what);
		if (broken.test(op, un(p))) {
			throw new AccessDeniedException(what);
		}
		if (log.size() - 1 != at) {
			return false;
		}
		if (mode == Mode.FAIL_ONCE) {
			throw new AccessDeniedException(what);
		}
		return mode == Mode.KILL;
	}

	private Killed die() {
		dead = true;
		return new Killed(log.get(log.size() - 1));
	}

	@Override
	public SeekableByteChannel newByteChannel(Path path, Set<? extends OpenOption> options, FileAttribute<?>... attrs) throws IOException {
		boolean write = options.contains(StandardOpenOption.WRITE) || options.contains(StandardOpenOption.APPEND);
		if (!write) {
			if (step("read", path)) {
				throw die();
			}
			return real.newByteChannel(un(path), options, attrs);
		}
		throw new UnsupportedOperationException("the mod writes through FileChannel, to be able to flush");
	}

	@Override
	public FileChannel newFileChannel(Path path, Set<? extends OpenOption> options, FileAttribute<?>... attrs) throws IOException {
		if (step("create", path)) {
			throw die();
		}
		FileChannel c = real.newFileChannel(own(path), options, attrs);
		return new FileChannel() {
			@Override
			public int write(ByteBuffer src) throws IOException {
				if (step("write", path)) {
					ByteBuffer half = src.duplicate();
					half.limit(half.position() + half.remaining() / 2);
					c.write(half);
					throw die();
				}
				return c.write(src);
			}

			@Override
			public void force(boolean metaData) throws IOException {
				if (step("force", path)) {
					throw die();
				}
				// not forced for real: it would only slow the tests down
			}

			@Override
			protected void implCloseChannel() throws IOException {
				c.close();
			}

			@Override
			public int read(ByteBuffer dst) {
				throw new UnsupportedOperationException();
			}

			@Override
			public long read(ByteBuffer[] dsts, int offset, int length) {
				throw new UnsupportedOperationException();
			}

			@Override
			public long write(ByteBuffer[] srcs, int offset, int length) {
				throw new UnsupportedOperationException();
			}

			@Override
			public long position() {
				throw new UnsupportedOperationException();
			}

			@Override
			public FileChannel position(long newPosition) {
				throw new UnsupportedOperationException();
			}

			@Override
			public long size() {
				throw new UnsupportedOperationException();
			}

			@Override
			public FileChannel truncate(long size) {
				throw new UnsupportedOperationException();
			}

			@Override
			public long transferTo(long position, long count, WritableByteChannel target) {
				throw new UnsupportedOperationException();
			}

			@Override
			public long transferFrom(ReadableByteChannel src, long position, long count) {
				throw new UnsupportedOperationException();
			}

			@Override
			public int read(ByteBuffer dst, long position) {
				throw new UnsupportedOperationException();
			}

			@Override
			public int write(ByteBuffer src, long position) {
				throw new UnsupportedOperationException();
			}

			@Override
			public MappedByteBuffer map(MapMode mode, long position, long size) {
				throw new UnsupportedOperationException();
			}

			@Override
			public FileLock lock(long position, long size, boolean shared) {
				throw new UnsupportedOperationException();
			}

			@Override
			public FileLock tryLock(long position, long size, boolean shared) {
				throw new UnsupportedOperationException();
			}
		};
	}

	@Override
	public void copy(Path s, Path t, CopyOption... o) throws IOException {
		throw new UnsupportedOperationException("a copy can stop halfway; rename instead");
	}

	@Override
	public void move(Path s, Path t, CopyOption... o) throws IOException {
		if (broken.test("move", un(s))) {
			throw new AccessDeniedException("move " + un(s).getFileName());
		}
		if (step("move " + un(s).getFileName() + " ->", t)) {
			throw die();
		}
		real.move(own(s), un(t), o);
	}

	@Override
	public void delete(Path p) throws IOException {
		if (step("delete", p)) {
			throw die();
		}
		real.delete(own(p));
	}

	@Override
	public void createDirectory(Path dir, FileAttribute<?>... attrs) throws IOException {
		real.createDirectory(un(dir), attrs);
	}

	@Override
	public DirectoryStream<Path> newDirectoryStream(Path dir, DirectoryStream.Filter<? super Path> f) throws IOException {
		if (step("list", dir)) {
			throw die();
		}
		List<Path> files = new ArrayList<>();
		try (DirectoryStream<Path> d = real.newDirectoryStream(un(dir), f)) {
			d.forEach(p -> files.add(wrap(p)));
		}
		return new DirectoryStream<>() {
			@Override
			public Iterator<Path> iterator() {
				return files.iterator();
			}

			@Override
			public void close() {}
		};
	}

	@Override
	public boolean isSameFile(Path a, Path b) throws IOException {
		return real.isSameFile(un(a), un(b));
	}

	@Override
	public boolean isHidden(Path p) throws IOException {
		return real.isHidden(un(p));
	}

	@Override
	public FileStore getFileStore(Path p) throws IOException {
		return real.getFileStore(un(p));
	}

	@Override
	public void checkAccess(Path p, AccessMode... modes) throws IOException {
		real.checkAccess(un(p), modes);
	}

	@Override
	public <V extends FileAttributeView> V getFileAttributeView(Path p, Class<V> type, LinkOption... o) {
		return real.getFileAttributeView(un(p), type, o);
	}

	@Override
	public <A extends BasicFileAttributes> A readAttributes(Path p, Class<A> type, LinkOption... o) throws IOException {
		return real.readAttributes(un(p), type, o);
	}

	@Override
	public Map<String, Object> readAttributes(Path p, String a, LinkOption... o) throws IOException {
		return real.readAttributes(un(p), a, o);
	}

	@Override
	public void setAttribute(Path p, String a, Object v, LinkOption... o) throws IOException {
		real.setAttribute(un(p), a, v, o);
	}

	@Override
	public String getScheme() {
		return "fault";
	}

	@Override
	public FileSystem newFileSystem(URI uri, Map<String, ?> env) {
		throw new UnsupportedOperationException();
	}

	@Override
	public FileSystem getFileSystem(URI uri) {
		return fs;
	}

	@Override
	public Path getPath(URI uri) {
		throw new UnsupportedOperationException();
	}

	private final class Fs extends FileSystem {
		private final FileSystem d = FileSystems.getDefault();

		@Override
		public FileSystemProvider provider() {
			return FaultFs.this;
		}

		@Override
		public void close() {}

		@Override
		public boolean isOpen() {
			return true;
		}

		@Override
		public boolean isReadOnly() {
			return false;
		}

		@Override
		public String getSeparator() {
			return d.getSeparator();
		}

		@Override
		public Iterable<Path> getRootDirectories() {
			throw new UnsupportedOperationException();
		}

		@Override
		public Iterable<FileStore> getFileStores() {
			return d.getFileStores();
		}

		@Override
		public Set<String> supportedFileAttributeViews() {
			return d.supportedFileAttributeViews();
		}

		@Override
		public Path getPath(String first, String... more) {
			return wrap(d.getPath(first, more));
		}

		@Override
		public PathMatcher getPathMatcher(String s) {
			throw new UnsupportedOperationException();
		}

		@Override
		public UserPrincipalLookupService getUserPrincipalLookupService() {
			throw new UnsupportedOperationException();
		}

		@Override
		public WatchService newWatchService() {
			throw new UnsupportedOperationException();
		}
	}

	private final class P implements Path {
		private final Path d;

		private P(Path d) {
			this.d = d;
		}

		@Override
		public FileSystem getFileSystem() {
			return fs;
		}

		@Override
		public boolean isAbsolute() {
			return d.isAbsolute();
		}

		@Override
		public Path getRoot() {
			return wrap(d.getRoot());
		}

		@Override
		public Path getFileName() {
			return wrap(d.getFileName());
		}

		@Override
		public Path getParent() {
			return wrap(d.getParent());
		}

		@Override
		public int getNameCount() {
			return d.getNameCount();
		}

		@Override
		public Path getName(int i) {
			return wrap(d.getName(i));
		}

		@Override
		public Path subpath(int a, int b) {
			return wrap(d.subpath(a, b));
		}

		@Override
		public boolean startsWith(Path o) {
			return d.startsWith(un(o));
		}

		@Override
		public boolean endsWith(Path o) {
			return d.endsWith(un(o));
		}

		@Override
		public Path normalize() {
			return wrap(d.normalize());
		}

		@Override
		public Path resolve(Path o) {
			return wrap(d.resolve(un(o)));
		}

		@Override
		public Path relativize(Path o) {
			return wrap(d.relativize(un(o)));
		}

		@Override
		public URI toUri() {
			return d.toUri();
		}

		@Override
		public Path toAbsolutePath() {
			return wrap(d.toAbsolutePath());
		}

		@Override
		public Path toRealPath(LinkOption... o) throws IOException {
			return wrap(d.toRealPath(o));
		}

		@Override
		public WatchKey register(WatchService w, WatchEvent.Kind<?>[] e, WatchEvent.Modifier... m) {
			throw new UnsupportedOperationException();
		}

		@Override
		public int compareTo(Path o) {
			return d.compareTo(un(o));
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof P p && p.d.equals(d);
		}

		@Override
		public int hashCode() {
			return d.hashCode();
		}

		@Override
		public String toString() {
			return d.toString();
		}
	}
}
