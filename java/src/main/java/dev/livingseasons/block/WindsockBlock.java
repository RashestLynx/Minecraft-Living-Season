package dev.livingseasons.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** A striped sock on a pole. It streams away from the wind, and the harder it blows, the straighter it stands. */
public class WindsockBlock extends WeatherVaneBlock {
	/** 0 hangs down, 3 stands straight out. */
	public static final IntegerProperty LIFT = IntegerProperty.create("lift", 0, 3);

	public WindsockBlock(Properties props) {
		super(props);
		registerDefaultState(defaultBlockState().setValue(LIFT, 0));
	}

	@Override
	protected BlockState blown(BlockState s, ServerLevel level, BlockPos pos) {
		return super.blown(s, level, pos).setValue(LIFT, lift(wind(level, pos)));
	}

	public static int lift(double wind) {
		return Mth.clamp((int) (wind / 0.2), 0, 3);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		super.createBlockStateDefinition(b);
		b.add(LIFT);
	}
}
